package com.rabbitos3.launcher.ai

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.rabbitos3.launcher.data.LauncherConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

data class LocalVoiceInfo(
    val name: String,
    val displayLabel: String,
    val localeTag: String,
    val isOffline: Boolean,
    val quality: Int
)

data class VoiceState(
    val isListening: Boolean = false,
    val isSpeaking: Boolean = false,
    val isSynthesizingNeural: Boolean = false,
    val activeVoiceEngine: String = "",
    val partialTranscript: String = "",
    val rmsLevel: Float = 0f,
    val voiceError: String? = null,
    val speechAvailable: Boolean = true
)

/**
 * Manages Push-to-Talk speech input (SpeechRecognizer with offline preference when offline)
 * and dual-tier natural speech output:
 * 1. Gemini 3.8 Neural TTS (`gemini-3.8-flash-lite-tts` / `gemini-3.8-flash-tts`) when online for ultra-natural human voices
 * 2. Enhanced local Android TextToSpeech with selectable high-quality offline voices, rate & pitch tuning,
 *    and automatic instant fallback whenever offline or if neural synthesis fails.
 */
class VoiceController(
    private val context: Context,
    private val geminiClient: GeminiInteractionsClient,
    private val onFinalTranscript: (String) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(
        VoiceState(speechAvailable = SpeechRecognizer.isRecognitionAvailable(context))
    )
    val state: StateFlow<VoiceState> = _state.asStateFlow()

    private val _availableLocalVoices = MutableStateFlow<List<LocalVoiceInfo>>(emptyList())
    val availableLocalVoices: StateFlow<List<LocalVoiceInfo>> = _availableLocalVoices.asStateFlow()

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var mediaPlayer: MediaPlayer? = null
    private var activeTempAudioFile: File? = null
    private var neuralTtsJob: Job? = null

    private val ttsCacheDir: File by lazy {
        File(context.cacheDir, "justin_tts").apply { mkdirs() }
    }

    init {
        initTts()
    }

    private fun initTts() {
        tts = TextToSpeech(context.applicationContext) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) {
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _state.value = _state.value.copy(
                            isSpeaking = true,
                            isSynthesizingNeural = false,
                            activeVoiceEngine = "Local TTS"
                        )
                    }

                    override fun onDone(utteranceId: String?) {
                        _state.value = _state.value.copy(isSpeaking = false, activeVoiceEngine = "")
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _state.value = _state.value.copy(isSpeaking = false, activeVoiceEngine = "")
                    }
                })
                refreshLocalVoices()
            }
        }
    }

    fun refreshLocalVoices() {
        val engine = tts ?: return
        if (!ttsReady) return
        val voices = runCatching { engine.voices?.toList().orEmpty() }.getOrDefault(emptyList())
        if (voices.isEmpty()) return

        val filtered = voices
            .filter { v ->
                val features = v.features.orEmpty()
                !features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
            }
            .filter { v ->
                val lang = v.locale?.language?.lowercase(Locale.US).orEmpty()
                val sysLang = Locale.getDefault().language.lowercase(Locale.US)
                lang == "es" || lang == "en" || lang == sysLang
            }
            .sortedWith(
                compareByDescending<Voice> { !it.isNetworkConnectionRequired }
                    .thenByDescending { it.locale?.language.equals("es", ignoreCase = true) }
                    .thenByDescending { it.quality }
                    .thenBy { it.name }
            )

        // Build clean human-readable labels numbered per locale
        val countsByLocale = mutableMapOf<String, Int>()
        val mapped = filtered.take(18).map { v ->
            val locale = v.locale ?: Locale.getDefault()
            val localeTag = locale.toLanguageTag()
            val idx = (countsByLocale[localeTag] ?: 0) + 1
            countsByLocale[localeTag] = idx

            val langLabel = when (localeTag.lowercase(Locale.US)) {
                "es-mx" -> "Español MX"
                "es-us" -> "Español US"
                "es-es" -> "Español ES"
                "en-us" -> "English US"
                "en-gb" -> "English UK"
                else -> locale.getDisplayName(Locale("es")).replaceFirstChar { it.uppercase() }
            }
            val qualityBadge = when {
                v.quality >= Voice.QUALITY_VERY_HIGH -> " · HD"
                v.quality >= Voice.QUALITY_HIGH -> " · Alta"
                else -> ""
            }
            val netBadge = if (v.isNetworkConnectionRequired) " (red)" else ""

            LocalVoiceInfo(
                name = v.name,
                displayLabel = "$langLabel #$idx$qualityBadge$netBadge",
                localeTag = localeTag,
                isOffline = !v.isNetworkConnectionRequired,
                quality = v.quality
            )
        }
        _availableLocalVoices.value = mapped
    }

    fun startListening(languageTag: String, preferOffline: Boolean) {
        stopSpeaking()
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            _state.value = _state.value.copy(
                speechAvailable = false,
                voiceError = "No hay servicio de reconocimiento de voz en LineageOS. Usa el teclado o instala un motor offline."
            )
            return
        }

        if (speechRecognizer == null) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        _state.value = _state.value.copy(
                            isListening = true,
                            partialTranscript = "",
                            voiceError = null
                        )
                    }

                    override fun onBeginningOfSpeech() = Unit

                    override fun onRmsChanged(rmsdB: Float) {
                        val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                        _state.value = _state.value.copy(rmsLevel = normalized)
                    }

                    override fun onBufferReceived(buffer: ByteArray?) = Unit

                    override fun onEndOfSpeech() {
                        _state.value = _state.value.copy(isListening = false, rmsLevel = 0f)
                    }

                    override fun onError(error: Int) {
                        val msg = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH -> null
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> null
                            SpeechRecognizer.ERROR_NETWORK,
                            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Voz requiere paquete offline o Wi-Fi"
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Se requiere permiso de micrófono"
                            else -> "Error de voz ($error)"
                        }
                        _state.value = _state.value.copy(
                            isListening = false,
                            rmsLevel = 0f,
                            partialTranscript = "",
                            voiceError = msg
                        )
                    }

                    override fun onResults(results: Bundle?) {
                        val spoken = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        _state.value = _state.value.copy(
                            isListening = false,
                            rmsLevel = 0f,
                            partialTranscript = ""
                        )
                        if (spoken.isNotBlank()) {
                            onFinalTranscript(spoken)
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            .orEmpty()
                        if (partial.isNotBlank()) {
                            _state.value = _state.value.copy(partialTranscript = partial)
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
            }
        }

        val locale = resolveLocale(languageTag)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale.toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }

        runCatching {
            speechRecognizer?.startListening(intent)
        }.onFailure { err ->
            _state.value = _state.value.copy(
                isListening = false,
                voiceError = err.message ?: "No se pudo iniciar el micrófono"
            )
        }
    }

    fun stopListening() {
        runCatching { speechRecognizer?.stopListening() }
        _state.value = _state.value.copy(isListening = false, rmsLevel = 0f)
    }

    /**
     * Speaks a reply using Gemini 3.8 Neural TTS when online & enabled (for ultra-natural human voices),
     * automatically falling back to local Android TTS when offline or if neural synthesis fails.
     */
    fun speak(
        text: String,
        config: LauncherConfig,
        hasInternet: Boolean,
        forceLocal: Boolean = false
    ) {
        val clean = cleanForSpeech(text)
        if (clean.isBlank()) return

        stopSpeaking()

        val canUseNeural = !forceLocal &&
            config.useGeminiNeuralTts &&
            hasInternet &&
            config.geminiApiKey.isNotBlank()

        if (canUseNeural) {
            val voiceOpt = LauncherConfig.voiceOptionFor(config.geminiTtsVoice)
            neuralTtsJob = scope.launch {
                _state.value = _state.value.copy(
                    isSynthesizingNeural = true,
                    activeVoiceEngine = "Gemini 3.8 (${voiceOpt.label})",
                    voiceError = null
                )
                try {
                    val result = geminiClient.synthesizeSpeech(
                        apiKey = config.geminiApiKey,
                        model = config.geminiTtsModel,
                        text = clean.take(900),
                        voice = voiceOpt.id,
                        style = voiceOpt.styleHint
                    )
                    result.fold(
                        onSuccess = { wavBytes ->
                            playWavBytes(wavBytes, config.ttsSpeechRate, voiceOpt.label)
                        },
                        onFailure = {
                            // Automatic seamless fallback to offline Android TTS
                            _state.value = _state.value.copy(isSynthesizingNeural = false)
                            speakLocalTts(clean, config)
                        }
                    )
                } catch (e: CancellationException) {
                    _state.value = _state.value.copy(isSynthesizingNeural = false, isSpeaking = false)
                    throw e
                } catch (_: Exception) {
                    _state.value = _state.value.copy(isSynthesizingNeural = false)
                    speakLocalTts(clean, config)
                }
            }
        } else {
            speakLocalTts(clean, config)
        }
    }

    fun previewVoice(
        config: LauncherConfig,
        hasInternet: Boolean,
        forceLocal: Boolean = false
    ) {
        val sample = when (config.voiceLanguage) {
            "en-US" -> "Hey, I'm Justin. This is how my voice sounds when we chat."
            "es-ES" -> "Hola, soy Justin. Así suena mi voz natural para acompañarte cada día."
            else -> "Hola, soy Justin. Así suena mi voz para platicar contigo todo el día."
        }
        speak(sample, config, hasInternet, forceLocal = forceLocal)
    }

    private suspend fun playWavBytes(wavBytes: ByteArray, speed: Float, voiceLabel: String) {
        val tempFile = withContext(Dispatchers.IO) {
            // Cleanup old files in cache dir
            ttsCacheDir.listFiles()?.forEach { old ->
                if (System.currentTimeMillis() - old.lastModified() > 60_000L) old.delete()
            }
            val file = File(ttsCacheDir, "justin_tts_${System.currentTimeMillis()}.wav")
            FileOutputStream(file).use { it.write(wavBytes) }
            file
        }

        releaseMediaPlayer()
        activeTempAudioFile = tempFile

        val mp = MediaPlayer()
        mediaPlayer = mp
        try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            mp.setDataSource(tempFile.absolutePath)
            mp.setOnPreparedListener { player ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && speed != 1.0f) {
                    runCatching {
                        player.playbackParams = PlaybackParams().setSpeed(speed.coerceIn(0.75f, 1.4f))
                    }
                }
                _state.value = _state.value.copy(
                    isSynthesizingNeural = false,
                    isSpeaking = true,
                    activeVoiceEngine = "Gemini 3.8 ($voiceLabel)"
                )
                player.start()
            }
            mp.setOnCompletionListener {
                releaseMediaPlayer()
                _state.value = _state.value.copy(isSpeaking = false, activeVoiceEngine = "")
            }
            mp.setOnErrorListener { _, _, _ ->
                releaseMediaPlayer()
                _state.value = _state.value.copy(isSpeaking = false, isSynthesizingNeural = false, activeVoiceEngine = "")
                true
            }
            mp.prepareAsync()
        } catch (_: Exception) {
            releaseMediaPlayer()
            _state.value = _state.value.copy(isSpeaking = false, isSynthesizingNeural = false, activeVoiceEngine = "")
        }
    }

    private fun speakLocalTts(cleanText: String, config: LauncherConfig) {
        val engine = tts ?: return
        if (!ttsReady) return

        runCatching {
            val targetLocale = resolveLocale(config.voiceLanguage)
            val allVoices = engine.voices?.toList().orEmpty()

            val chosenVoice = if (config.localTtsVoiceName.isNotBlank()) {
                allVoices.firstOrNull { it.name == config.localTtsVoiceName }
            } else {
                // Auto-pick highest-quality local offline voice for target locale
                allVoices
                    .filter { v ->
                        !v.isNetworkConnectionRequired &&
                            v.locale?.language.equals(targetLocale.language, ignoreCase = true) &&
                            !(v.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) ?: false)
                    }
                    .sortedWith(
                        compareByDescending<Voice> { it.locale?.country.equals(targetLocale.country, ignoreCase = true) }
                            .thenByDescending { it.quality }
                    )
                    .firstOrNull()
            }

            if (chosenVoice != null) {
                engine.voice = chosenVoice
            } else {
                engine.language = targetLocale
            }

            engine.setSpeechRate(config.ttsSpeechRate.coerceIn(0.75f, 1.4f))
            engine.setPitch(config.ttsPitch.coerceIn(0.8f, 1.25f))
            engine.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, "justin_${System.currentTimeMillis()}")
        }
    }

    fun stopSpeaking() {
        neuralTtsJob?.cancel()
        neuralTtsJob = null
        releaseMediaPlayer()
        runCatching { tts?.stop() }
        _state.value = _state.value.copy(
            isSpeaking = false,
            isSynthesizingNeural = false,
            activeVoiceEngine = ""
        )
    }

    private fun releaseMediaPlayer() {
        runCatching {
            mediaPlayer?.let { mp ->
                if (mp.isPlaying) mp.stop()
                mp.release()
            }
        }
        mediaPlayer = null
        runCatching { activeTempAudioFile?.delete() }
        activeTempAudioFile = null
    }

    fun destroy() {
        stopSpeaking()
        scope.cancel()
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
        runCatching { tts?.stop(); tts?.shutdown() }
        tts = null
    }

    private fun resolveLocale(tag: String): Locale = when (tag) {
        "es-MX" -> Locale("es", "MX")
        "es-ES" -> Locale("es", "ES")
        "en-US" -> Locale.US
        else -> Locale.getDefault()
    }

    private fun cleanForSpeech(raw: String): String =
        raw.replace(Regex("\\[(?:MEMORY|KNOWLEDGE):[^\\]]+\\]", RegexOption.IGNORE_CASE), "")
            .replace(Regex("```[\\s\\S]*?```"), " ")
            .replace(Regex("[*_`#>]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(1_200)
}
