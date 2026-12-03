package com.rabbitos3.launcher.ai

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.system.Os
import java.io.File
import java.util.Locale

enum class NpuVendor(val displayName: String) {
    GOOGLE_TENSOR("Google Tensor NPU"),
    QUALCOMM_HTP("Qualcomm Hexagon HTP"),
    NONE("Sin NPU LiteRT")
}

enum class ModelTier(val label: String) {
    COMPACT_6GB("Compacto · ≤6 GB RAM"),
    BALANCED_8GB("Equilibrado · 8–11 GB RAM"),
    FLAGSHIP_12GB("Flagship · 12+ GB RAM")
}

data class HardwareProfile(
    val deviceModel: String = "Android",
    val socModel: String = "Desconocido",
    val socManufacturer: String = "",
    val totalRamGb: Float = 4f,
    val cpuCores: Int = 4,
    val is64Bit: Boolean = true,
    val hasOpenClGpu: Boolean = false,
    val npuVendor: NpuVendor = NpuVendor.NONE,
    val tensorGeneration: Int? = null,
    val hasBundledNpuRuntime: Boolean = false,
    val modelTier: ModelTier = ModelTier.COMPACT_6GB,
    val recommendedPresetId: String = "qwen3_0_6b",
    val bestAcceleratorLabel: String = "CPU",
    val recommendationSummary: String = ""
) {
    val canAttemptNpu: Boolean
        get() = npuVendor != NpuVendor.NONE && hasBundledNpuRuntime && is64Bit
}

/**
 * Profiles the host Android hardware (SoC, RAM, OpenCL GPU, NPU vendor & generation)
 * so Justin automatically selects the fastest LiteRT-LM accelerator cascade (NPU -> GPU -> CPU)
 * and recommends the ideal offline model for the device.
 */
object HardwareProfiler {

    private val OPENCL_CANDIDATE_PATHS = listOf(
        "/vendor/lib64/libOpenCL.so",
        "/system/vendor/lib64/libOpenCL.so",
        "/vendor/lib64/libOpenCL-pixel.so",
        "/vendor/lib64/libOpenCL-car.so",
        "/vendor/lib64/egl/libGLES_mali.so",
        "/system/lib64/libOpenCL.so"
    )

    fun inspect(context: Context): HardwareProfile {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val totalRamGb = if (memInfo.totalMem > 0L) {
            memInfo.totalMem.toFloat() / (1024f * 1024f * 1024f)
        } else {
            4f
        }

        val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val is64Bit = Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()
        val deviceModel = buildString {
            val man = Build.MANUFACTURER.orEmpty().trim()
            val mod = Build.MODEL.orEmpty().trim()
            if (mod.startsWith(man, ignoreCase = true)) append(mod)
            else append("$man $mod".trim())
        }.ifBlank { "Android" }

        val socModel = detectSocModel()
        val socMan = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MANUFACTURER.orEmpty().trim()
        } else {
            ""
        }

        val hasOpenCl = OPENCL_CANDIDATE_PATHS.any { File(it).exists() }
        val (npuVendor, tensorGen) = detectNpuSupport(socModel, socMan, Build.HARDWARE.orEmpty(), Build.BOARD.orEmpty())

        val nativeLibDir = context.applicationInfo.nativeLibraryDir.orEmpty()
        val hasBundledRuntime = when (npuVendor) {
            NpuVendor.GOOGLE_TENSOR -> File(nativeLibDir, "libLiteRtDispatch_GoogleTensor.so").exists()
            NpuVendor.QUALCOMM_HTP -> File(nativeLibDir, "libLiteRtDispatch_Qualcomm.so").exists()
            NpuVendor.NONE -> false
        }

        val tier = when {
            totalRamGb >= 10.5f -> ModelTier.FLAGSHIP_12GB
            totalRamGb >= 7.0f -> ModelTier.BALANCED_8GB
            else -> ModelTier.COMPACT_6GB
        }

        val recommendedPresetId = when {
            npuVendor == NpuVendor.GOOGLE_TENSOR && tensorGen != null && tensorGen >= 6 && totalRamGb >= 7.5f ->
                "gemma4_e2b_tensor_g6"
            npuVendor == NpuVendor.GOOGLE_TENSOR && tensorGen != null && tensorGen >= 5 && totalRamGb >= 7.5f ->
                "gemma4_e2b_tensor_g5"
            tier == ModelTier.FLAGSHIP_12GB -> "gemma4_e4b"
            tier == ModelTier.BALANCED_8GB && hasOpenCl -> "gemma4_e2b_gpu"
            tier == ModelTier.BALANCED_8GB -> "gemma4_e2b"
            else -> "qwen3_0_6b"
        }

        val bestAccel = when {
            npuVendor != NpuVendor.NONE && hasBundledRuntime -> {
                val gpuPart = if (hasOpenCl) " → GPU" else ""
                "NPU (${npuVendor.displayName})$gpuPart → CPU"
            }
            hasOpenCl -> "GPU (OpenCL) → CPU ($cpuCores núcleos)"
            else -> "CPU XNNPack ($cpuCores núcleos)"
        }

        val summary = when {
            npuVendor == NpuVendor.GOOGLE_TENSOR && tensorGen != null && tensorGen >= 5 ->
                "Tensor G$tensorGen detectado con NPU LiteRT lista. Usa un modelo Tensor NPU para máxima velocidad y mínima batería."
            npuVendor == NpuVendor.GOOGLE_TENSOR ->
                "Google Tensor detectado (${String.format(Locale.US, "%.1f", totalRamGb)} GB RAM). Justin usará GPU/NPU según compatibilidad del modelo."
            npuVendor == NpuVendor.QUALCOMM_HTP ->
                "Snapdragon con Hexagon HTP detectado. Justin intentará NPU → GPU OpenCL → CPU automáticamente."
            tier == ModelTier.COMPACT_6GB && hasOpenCl ->
                "Dispositivo compacto (${String.format(Locale.US, "%.1f", totalRamGb)} GB RAM, GPU OpenCL). Ideal: Qwen3 0.6B con aceleración automática GPU → CPU."
            tier == ModelTier.COMPACT_6GB ->
                "Dispositivo compacto (${String.format(Locale.US, "%.1f", totalRamGb)} GB RAM). Ideal: Qwen3 0.6B optimizado en CPU ($cpuCores hilos)."
            tier == ModelTier.FLAGSHIP_12GB ->
                "Hardware de gama alta (${String.format(Locale.US, "%.1f", totalRamGb)} GB RAM). Puedes correr Gemma 4 E4B offline sin problema."
            else ->
                "Hardware equilibrado (${String.format(Locale.US, "%.1f", totalRamGb)} GB RAM). Ideal: Gemma 4 E2B con aceleración automática."
        }

        return HardwareProfile(
            deviceModel = deviceModel,
            socModel = socModel,
            socManufacturer = socMan,
            totalRamGb = totalRamGb,
            cpuCores = cpuCores,
            is64Bit = is64Bit,
            hasOpenClGpu = hasOpenCl,
            npuVendor = npuVendor,
            tensorGeneration = tensorGen,
            hasBundledNpuRuntime = hasBundledRuntime,
            modelTier = tier,
            recommendedPresetId = recommendedPresetId,
            bestAcceleratorLabel = bestAccel,
            recommendationSummary = summary
        )
    }

    /**
     * LiteRT's Backend.NPU(dir) scans the directory and loads the first `libLiteRtDispatch_*.so` it finds.
     * Because Justin bundles BOTH Google Tensor and Qualcomm NPU runtimes, we isolate ONLY the matching
     * vendor libraries via symlinks inside `filesDir/npu_dispatch/<vendor>/` so they never collide.
     */
    fun prepareIsolatedNpuDispatchDir(context: Context, profile: HardwareProfile): String? {
        if (!profile.canAttemptNpu) return null
        val nativeLibDir = File(context.applicationInfo.nativeLibraryDir ?: return null)
        val requiredFiles = when (profile.npuVendor) {
            NpuVendor.GOOGLE_TENSOR -> listOf(
                "libLiteRtDispatch_GoogleTensor.so",
                "libLiteRtCompilerPlugin_google_tensor.so"
            )
            NpuVendor.QUALCOMM_HTP -> listOf(
                "libLiteRtDispatch_Qualcomm.so",
                "libLiteRtCompilerPlugin_Qualcomm.so"
            )
            NpuVendor.NONE -> return null
        }

        val dispatchLib = File(nativeLibDir, requiredFiles.first())
        if (!dispatchLib.exists()) return null

        val isolatedDir = File(context.filesDir, "npu_dispatch/${profile.npuVendor.name.lowercase(Locale.US)}")
        isolatedDir.mkdirs()

        // Clean any stale libs from previous installs or different vendor
        isolatedDir.listFiles()?.forEach { it.delete() }

        for (fileName in requiredFiles) {
            val src = File(nativeLibDir, fileName)
            if (!src.exists()) continue
            val dst = File(isolatedDir, fileName)
            val linked = runCatching {
                Os.symlink(src.absolutePath, dst.absolutePath)
                true
            }.getOrDefault(false)
            if (!linked) {
                runCatching { src.copyTo(dst, overwrite = true) }
            }
        }

        return if (File(isolatedDir, requiredFiles.first()).exists()) isolatedDir.absolutePath else null
    }

    private fun detectSocModel(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val s = Build.SOC_MODEL.orEmpty().trim()
            if (s.isNotBlank() && !s.equals("unknown", ignoreCase = true)) {
                return s
            }
        }
        val cpuHardware = runCatching {
            File("/proc/cpuinfo").useLines { lines ->
                lines.firstOrNull { it.startsWith("Hardware", ignoreCase = true) }
                    ?.substringAfter(':')
                    ?.trim()
            }
        }.getOrNull().orEmpty()

        return when {
            cpuHardware.isNotBlank() -> cpuHardware
            Build.BOARD.isNotBlank() && Build.BOARD != "unknown" -> "${Build.HARDWARE} (${Build.BOARD})"
            else -> Build.HARDWARE.ifBlank { "Desconocido" }
        }
    }

    private fun detectNpuSupport(
        socModel: String,
        socManufacturer: String,
        hardware: String,
        board: String
    ): Pair<NpuVendor, Int?> {
        val combined = "$socModel $socManufacturer $hardware $board".lowercase(Locale.US)

        // Google Tensor detection (G4 / G5 / G6+)
        if (combined.contains("tensor") ||
            combined.contains("laguna") ||
            combined.contains("zumapro") ||
            combined.contains("zuma") ||
            combined.contains("gs201") ||
            combined.contains("gs101")
        ) {
            val gen = when {
                combined.contains("g6") || combined.contains("tensor 6") -> 6
                combined.contains("g5") || combined.contains("laguna") || combined.contains("tensor 5") -> 5
                combined.contains("g4") || combined.contains("zumapro") -> 4
                combined.contains("g3") || combined.contains("zuma") -> 3
                else -> null
            }
            // LiteRT Google Tensor NPU dispatch targets Tensor G5+ (and experimental G4)
            return if (gen != null && gen >= 4) {
                NpuVendor.GOOGLE_TENSOR to gen
            } else {
                NpuVendor.NONE to gen
            }
        }

        // Qualcomm Hexagon HTP v69+ (Snapdragon 8 Gen 1 / 2 / 3 / Elite / 7+ Gen 3 / QCS8275)
        // Note: Pixel 4a's SM7150 / Snapdragon 730G has Hexagon 688 DSP which is NOT HTP-supported.
        val htpMatch = Regex(
            "(sm8450|sm8475|sm8550|sm8650|sm8750|sm8850|sm7675|sm8635|qcs8275|8 elite|8 gen [2345]|oryon)"
        ).containsMatchIn(combined)
        if (htpMatch) {
            return NpuVendor.QUALCOMM_HTP to null
        }

        return NpuVendor.NONE to null
    }
}
