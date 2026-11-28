package com.example.memorybridge

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.os.Bundle as AndroidBundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import java.util.Locale
import java.util.UUID

internal fun speechLocale(language: String): Locale = when {
    language.contains("中") || language.contains("mandarin", true) || language.contains("chinese", true) ->
        Locale.forLanguageTag("zh-SG")
    language.contains("hokkien", true) -> Locale.forLanguageTag("nan-SG")
    else -> Locale.forLanguageTag("en-SG")
}

/** Silence tolerances and echo guards tuned for elderly speech (UX issue P0-1). */
object SpeechTiming {
    const val COMPLETE_SILENCE_MS = 2_500L
    const val POSSIBLY_COMPLETE_SILENCE_MS = 2_000L
    /** Wait after our own speech ends before reopening the mic, so it never hears the tail. */
    const val RELISTEN_DELAY_MS = 1_200L
    const val HARDWARE_LISTEN_DELAY_MS = 900L
}

class VoiceInputController internal constructor(
    private val recognizer: SpeechRecognizer,
    private val language: String,
    private val result: (String) -> Unit,
    private val error: (String) -> Unit,
    private val finished: () -> Unit
) {
    private var active = false
    init {
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                // The microphone is genuinely open now, not before: RECORDING_ON fires here.
                RecordingBus.started()
            }
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onResults(results: Bundle?) {
                active = false
                RecordingBus.stopped() // ASR terminated: RECORDING_OFF
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()?.trim().orEmpty()
                finished()
                if (text.isBlank()) error("I could not hear any words. You can try again or type instead.")
                else result(text)
            }

            override fun onError(code: Int) {
                active = false
                RecordingBus.stopped() // recognizer terminated with an error: RECORDING_OFF
                finished()
                val message = when (code) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is needed for voice input."
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        "Speech recognition is unavailable without a connection. You can type instead."
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                        "I could not understand that. Please try again or type instead."
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "The microphone is busy. Please wait and try again."
                    else -> "Speech recognition is unavailable right now. You can type instead."
                }
                error(message)
            }
        })
    }

    fun start() {
        if (active) return
        active = true
        try {
            recognizer.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, speechLocale(language).toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, speechLocale(language).toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, "com.example.memorybridge")
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
            // Older speakers pause mid-sentence; give them time before deciding they are done.
            // The user can also tap (or press the dock button) to finish early.
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 2_000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, SpeechTiming.COMPLETE_SILENCE_MS)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, SpeechTiming.POSSIBLY_COMPLETE_SILENCE_MS)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak one message")
        })
        } catch (_: Exception) {
            active = false
            RecordingBus.failed() // a pending recording request could not be fulfilled
            error("Speech recognition could not start. Please try again or type instead.")
        }
    }

    fun stop() {
        // Recording stopped by the user (hardware second press or touchscreen): RECORDING_OFF
        // fires immediately; a late onResults/onError later is a harmless duplicate.
        RecordingBus.stopped()
        recognizer.stopListening()
    }
    fun cancel() {
        RecordingBus.stopped()
        active = false
        recognizer.cancel()
    }
    fun destroy() = recognizer.destroy()
}

@Composable
fun rememberVoiceInput(
    language: String,
    onResult: (String) -> Unit,
    onError: (String) -> Unit,
    onFinished: () -> Unit
): VoiceInputController? {
    val context = LocalContext.current
    val currentResult = rememberUpdatedState(onResult)
    val currentError = rememberUpdatedState(onError)
    val currentFinished = rememberUpdatedState(onFinished)
    val controller = remember(language) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) null
        else VoiceInputController(
            SpeechRecognizer.createSpeechRecognizer(context), language,
            { currentResult.value(it) }, { currentError.value(it) }, { currentFinished.value() }
        )
    }
    DisposableEffect(controller) { onDispose { controller?.destroy() } }
    return controller
}

class SpeechOutputController internal constructor(context: Context, language: String) {
    private val main = Handler(Looper.getMainLooper())
    private var ready = false
    var onStart: () -> Unit = {}
    var onDone: () -> Unit = {}
    var onError: (String) -> Unit = {}
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val speechAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(speechAttributes)
        .setOnAudioFocusChangeListener { }
        .build()

    private val tts = TextToSpeech(context.applicationContext) { status ->
        ready = status == TextToSpeech.SUCCESS
        if (ready) ttsLanguage(language)
    }

    init {
        tts.setAudioAttributes(speechAttributes)
        // Slightly slower speech makes words clearer without sounding unnaturally slow.
        tts.setSpeechRate(0.88f)
        tts.setPitch(1.0f)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                main.post { this@SpeechOutputController.onStart() }
            }
            override fun onDone(utteranceId: String?) {
                audioManager.abandonAudioFocusRequest(focusRequest)
                main.post { this@SpeechOutputController.onDone() }
            }
            @Deprecated("Deprecated by Android")
            override fun onError(utteranceId: String?) {
                audioManager.abandonAudioFocusRequest(focusRequest)
                main.post {
                    this@SpeechOutputController.onError("Spoken response is unavailable. The reply remains on screen.")
                }
            }
        })
    }

    private fun ttsLanguage(language: String) {
        val locale = speechLocale(language)
        val result = tts.setLanguage(locale)
        tts.voices
            ?.filter { it.locale.language == locale.language && !it.isNetworkConnectionRequired }
            ?.maxByOrNull { it.quality }
            ?.let { tts.voice = it }
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            main.post { onError("The selected spoken language is not installed. The reply remains on screen.") }
        }
    }

    fun speak(text: String) {
        if (!ready || text.isBlank()) return
        audioManager.requestAudioFocus(focusRequest)
        val params = AndroidBundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, params, "memorykaki-${UUID.randomUUID()}")
    }

    fun stop() {
        tts.stop()
        audioManager.abandonAudioFocusRequest(focusRequest)
        onDone()
    }

    fun shutdown() {
        tts.stop()
        tts.shutdown()
    }
}

@Composable
fun rememberSpeechOutput(
    language: String,
    onStart: () -> Unit,
    onDone: () -> Unit,
    onError: (String) -> Unit
): SpeechOutputController {
    val context = LocalContext.current
    val output = remember(language) { SpeechOutputController(context, language) }
    output.onStart = onStart
    output.onDone = onDone
    output.onError = onError
    DisposableEffect(output) { onDispose { output.shutdown() } }
    return output
}
