package com.rabbitos3.launcher.ai

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class OfflineModelPreset(
    val id: String,
    val name: String,
    val fileName: String,
    val sizeLabel: String,
    val description: String,
    val downloadUrl: String,
    val requiresHfToken: Boolean = false,
    val hardwareBadge: String = "CPU / GPU",
    val tensorGenOnly: Int? = null
)

data class ModelDownloadState(
    val isDownloading: Boolean = false,
    val activeModelId: String? = null,
    val progress: Float = 0f,
    val downloadedMb: Float = 0f,
    val totalMb: Float = 0f,
    val statusText: String = "",
    val error: String? = null
)

class ModelDownloadManager(private val context: Context) {

    val modelsDir: File = File(context.filesDir, "models").apply { mkdirs() }

    private val _state = MutableStateFlow(ModelDownloadState())
    val state: StateFlow<ModelDownloadState> = _state.asStateFlow()

    @Volatile
    private var cancelled = false

    fun listInstalledModels(): List<File> =
        modelsDir.listFiles()
            ?.filter { it.isFile && (it.name.endsWith(".litertlm") || it.name.endsWith(".task")) && it.length() > 1_000_000L }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()

    fun cancelDownload() {
        cancelled = true
    }

    suspend fun downloadModel(
        preset: OfflineModelPreset,
        hfToken: String = ""
    ): Result<File> = withContext(Dispatchers.IO) {
        cancelled = false
        val targetFile = File(modelsDir, preset.fileName)
        val tmpFile = File(modelsDir, "${preset.fileName}.part")

        _state.value = ModelDownloadState(
            isDownloading = true,
            activeModelId = preset.id,
            statusText = "Conectando con Hugging Face..."
        )

        var conn: HttpURLConnection? = null
        try {
            var currentUrl = preset.downloadUrl
            var redirects = 0
            while (redirects < 6) {
                currentCoroutineContext().ensureActive()
                conn?.disconnect()
                conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 20_000
                    readTimeout = 30_000
                    setRequestProperty("User-Agent", "JustinAssistant-Android/2.3")
                    if (hfToken.isNotBlank()) {
                        setRequestProperty("Authorization", "Bearer ${hfToken.trim()}")
                    }
                }
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location") ?: break
                    currentUrl = if (loc.startsWith("http")) loc else URL(URL(currentUrl), loc).toString()
                    redirects++
                } else {
                    break
                }
            }

            val finalConn = conn ?: throw IllegalStateException("Error de conexión")
            val statusCode = finalConn.responseCode
            if (statusCode !in 200..299) {
                val hint = if (statusCode == 401 || statusCode == 403) {
                    "Requiere token de Hugging Face y aceptar licencia ($statusCode)"
                } else {
                    "Error al descargar (HTTP $statusCode)"
                }
                throw IllegalStateException(hint)
            }

            val totalBytes = finalConn.contentLengthLong
            val totalMb = if (totalBytes > 0) totalBytes / (1024f * 1024f) else 0f
            var downloadedBytes = 0L
            var lastUiUpdateMs = 0L

            finalConn.inputStream.use { input ->
                FileOutputStream(tmpFile).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        if (cancelled) throw CancellationException("Descarga cancelada")
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloadedBytes += read

                        val now = System.currentTimeMillis()
                        if (now - lastUiUpdateMs >= 200L) {
                            lastUiUpdateMs = now
                            val dlMb = downloadedBytes / (1024f * 1024f)
                            val prog = if (totalBytes > 0) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
                            _state.value = ModelDownloadState(
                                isDownloading = true,
                                activeModelId = preset.id,
                                progress = prog,
                                downloadedMb = dlMb,
                                totalMb = totalMb,
                                statusText = if (totalMb > 0f) {
                                    String.format(Locale.US, "%.0f / %.0f MB", dlMb, totalMb)
                                } else {
                                    String.format(Locale.US, "%.0f MB descargados", dlMb)
                                }
                            )
                        }
                    }
                    output.flush()
                }
            }

            if (targetFile.exists()) targetFile.delete()
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }

            _state.value = ModelDownloadState(
                isDownloading = false,
                statusText = "Listo: ${preset.name}"
            )
            Result.success(targetFile)
        } catch (e: CancellationException) {
            tmpFile.delete()
            _state.value = ModelDownloadState(isDownloading = false, statusText = "Descarga cancelada")
            Result.failure(e)
        } catch (e: Exception) {
            tmpFile.delete()
            _state.value = ModelDownloadState(
                isDownloading = false,
                error = e.message ?: "Error de descarga"
            )
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun importLocalUri(uri: Uri, suggestedName: String): Result<File> = withContext(Dispatchers.IO) {
        val safeName = suggestedName
            .ifBlank { "custom_model_${System.currentTimeMillis()}.litertlm" }
            .let { if (it.endsWith(".litertlm") || it.endsWith(".task")) it else "$it.litertlm" }
        val target = File(modelsDir, safeName)

        _state.value = ModelDownloadState(
            isDownloading = true,
            statusText = "Copiando $safeName al almacenamiento local..."
        )
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(target).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            } ?: throw IllegalStateException("No se pudo leer el archivo seleccionado")
            _state.value = ModelDownloadState(isDownloading = false, statusText = "Importado $safeName")
            target
        }.onFailure { err ->
            target.delete()
            _state.value = ModelDownloadState(isDownloading = false, error = err.message)
        }
    }

    fun deleteModel(file: File): Boolean = runCatching { file.delete() }.getOrDefault(false)

    companion object {
        val ALL_PRESETS = listOf(
            OfflineModelPreset(
                id = "qwen3_0_6b",
                name = "Qwen3 0.6B (Rápido · 6 GB RAM)",
                fileName = "Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
                sizeLabel = "~600 MB",
                description = "Sin token HF. Fluido y veloz en Pixel 4a y equipos de 6 GB RAM.",
                downloadUrl = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
                requiresHfToken = false,
                hardwareBadge = "GPU / CPU"
            ),
            OfflineModelPreset(
                id = "gemma4_e2b_gpu",
                name = "Gemma 4 E2B GPU (OpenCL · 8+ GB)",
                fileName = "gemma-4-E2B-it-gpu.litertlm",
                sizeLabel = "~2.3 GB",
                description = "Gemma 4 optimizado para GPU OpenCL. Más inteligente y veloz en equipos con 8+ GB RAM.",
                downloadUrl = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it-gpu.litertlm",
                requiresHfToken = false,
                hardwareBadge = "GPU OpenCL"
            ),
            OfflineModelPreset(
                id = "gemma4_e2b",
                name = "Gemma 4 E2B Universal (8+ GB)",
                fileName = "gemma-4-E2B-it.litertlm",
                sizeLabel = "~2.6 GB",
                description = "Gemma 4 universal (CPU y GPU). Excelente balance de calidad y memoria.",
                downloadUrl = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm",
                requiresHfToken = false,
                hardwareBadge = "CPU / GPU"
            ),
            OfflineModelPreset(
                id = "gemma4_e2b_tensor_g5",
                name = "Gemma 4 E2B · Tensor G5 NPU",
                fileName = "gemma-4-E2B-it_Google_Tensor_G5.litertlm",
                sizeLabel = "~3.2 GB",
                description = "Compilado AOT para la NPU del Google Tensor G5. Máxima velocidad y mínima batería.",
                downloadUrl = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it_Google_Tensor_G5.litertlm",
                requiresHfToken = false,
                hardwareBadge = "Tensor G5 NPU",
                tensorGenOnly = 5
            ),
            OfflineModelPreset(
                id = "gemma4_e2b_tensor_g6",
                name = "Gemma 4 E2B · Tensor G6 NPU",
                fileName = "gemma-4-E2B-it_Google_Tensor_G6.litertlm",
                sizeLabel = "~3.4 GB",
                description = "Compilado AOT para la NPU del Google Tensor G6. Máxima velocidad y mínima batería.",
                downloadUrl = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it_Google_Tensor_G6.litertlm",
                requiresHfToken = false,
                hardwareBadge = "Tensor G6 NPU",
                tensorGenOnly = 6
            ),
            OfflineModelPreset(
                id = "gemma4_e4b",
                name = "Gemma 4 E4B Flagship (12+ GB RAM)",
                fileName = "gemma-4-E4B-it.litertlm",
                sizeLabel = "~3.7 GB",
                description = "Máxima inteligencia offline para dispositivos con 12 GB o más de RAM.",
                downloadUrl = "https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/resolve/main/gemma-4-E4B-it.litertlm",
                requiresHfToken = false,
                hardwareBadge = "Flagship 12GB+"
            )
        )

        /**
         * Returns the presets tailored to the detected hardware:
         * - Only shows Tensor G5/G6 AOT NPU presets when that Tensor SoC is detected
         * - Places the recommended preset for the user's phone first
         */
        fun presetsForHardware(profile: HardwareProfile): List<OfflineModelPreset> {
            val filtered = ALL_PRESETS.filter { preset ->
                preset.tensorGenOnly == null ||
                    (profile.npuVendor == NpuVendor.GOOGLE_TENSOR && profile.tensorGeneration == preset.tensorGenOnly)
            }
            return filtered.sortedByDescending { it.id == profile.recommendedPresetId }
        }
    }
}
