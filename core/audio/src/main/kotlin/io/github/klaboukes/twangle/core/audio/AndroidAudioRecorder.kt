package io.github.klaboukes.twangle.core.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.os.Build
import android.util.Log
import android.view.accessibility.AccessibilityManager
import androidx.annotation.RequiresApi
import androidx.annotation.RequiresPermission
import androidx.core.content.ContextCompat
import io.github.klaboukes.twangle.core.dsp.pitch.UltrasoundFilter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/**
 * [AudioRecorder] backed by `android.media.AudioRecord`: mono, `ENCODING_PCM_FLOAT`, at the
 * device's native rate ([SampleRateSelector]), inputs from [AudioSourceSelector] (unprocessed
 * first, voice recognition as the fallback). If no input opens at that rate, the next rate the
 * device accepts is tried ([openFirst]) and [config] changes to it, for this and later sessions.
 * An input that records only exact zeros from its first sample gives way to the next one within
 * the session ([FallbackReader]), and is skipped for the app's life once that one hears the room;
 * one that worked before is opened once more first, and skipped only after two such sessions running.
 * While a Bluetooth headset is connected it asks for the built-in mic ([InputDeviceSelector]).
 * Speech effects a maker attached to the recording (automatic gain, noise suppression, echo
 * cancelling) are switched off while it records ([SpeechEffectsOff]); the log says once per input
 * which ones the phone has and what was done.
 * A phone that refuses float recording at every rate and input records in 16-bit instead
 * ([SampleFormat.PCM_16BIT], tried only once the whole float search failed); [Pcm16Reads] turns
 * its samples into floats in −1..1, so the chunks are the same either way. Like the rate, the
 * format that opened is tried first next time.
 * Ultrasound is filtered out of every chunk ([UltrasoundFilter]): a phone whose proximity sensor is one fills the
 * microphone with it while TalkBack is on.
 * Chunks last about 21 ms at any rate unless [chunkSize] is given.
 *
 * The blocking `read()` runs on a thread of the recorder's own at audio priority
 * ([audioThreadDispatcher]), so it never starves other coroutines and a busy phone can't hold it
 * back long enough to overrun the record buffer. What asks the audio server runs there too, as the
 * microphone first opens, not in the constructor (on the main thread; on the watch at every start):
 * the rates the phone accepts ([RecordRates]) and whether it offers unprocessed audio. Until the
 * microphone opened, [config] says [AudioConfig.DEFAULT_SAMPLE_RATE].
 * Chunks come from a pool of [POOL_SIZE] arrays allocated once per collection, so recording
 * creates no garbage per chunk. [ChunkReader] fills them and notices a microphone that stops
 * really listening mid-session; on Android 10+ an `AudioRecordingCallback` tells it when Android
 * silences this recording for another app (a call, an assistant). Failures end the flow with an
 * [AudioRecorderException]; before Android 10, a start that finds the microphone busy is first
 * tried again, for up to about 6 s while another of the app's recordings holds it, else about 1 s
 * ([retryingBusyStart]).
 *
 * [formats] are the sample formats to try, in order: both in the app; the on-device tests pass
 * 16-bit alone to record that way on a phone that would take float, and no [filtersUltrasound] to see its steps.
 */
class AndroidAudioRecorder internal constructor(
    context: Context,
    private val chunkSize: Int?,
    private val formats: List<SampleFormat>,
    private val filtersUltrasound: Boolean = true,
) : AudioRecorder {

    constructor(context: Context, chunkSize: Int? = null) : this(context, chunkSize, SampleFormat.entries)

    private val appContext: Context = context.applicationContext
    private val audioManager: AudioManager = appContext.getSystemService(AudioManager::class.java)

    // Every rate the device says it can record at in each format, best first, asked on the read
    // thread the first time the microphone opens; what opened last is tried first.
    private val rates = RecordRates(formats) { format ->
        SampleRateSelector.candidates(SampleRateSelector.nativeRateProperty(audioManager))
            .filter { AudioRecord.getMinBufferSize(it, CHANNEL_MASK, format.encoding) > 0 }
    }

    @Volatile
    override var config: AudioConfig = configFor(AudioConfig.DEFAULT_SAMPLE_RATE)
        private set

    // Asked on the read thread too, the first time the microphone opens.
    private val unprocessedOffered: Boolean by lazy { AudioSourceSelector.supportsUnprocessed(audioManager) }
    private val accessibilityManager: AccessibilityManager = appContext.getSystemService(AccessibilityManager::class.java)

    // Each time the microphone opens, as a screen reader may have been turned on or off meanwhile
    // (AudioSourceSelector.candidates says why it counts). A screen reader is on while touch exploration is,
    // as AndroidScreenReaderSpeech takes it.
    private val allInputs: List<AudioInput>
        get() = AudioSourceSelector.candidates(unprocessedOffered, accessibilityManager.isTouchExplorationEnabled)

    private val readDispatcher = audioThreadDispatcher(READ_THREAD_NAME)

    /** The input currently recording, or null when the microphone is closed. */
    @Volatile
    override var activeInput: AudioInput? = null
        private set

    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    override fun chunks(): Flow<FloatArray> =
        // Before Android 10 a recording that is still kept (the tuner's 5 s grace) makes ours fail to start: tried
        // again until it lets go, another app's for about 1 s. From Android 10 the microphone is shared, and a busy
        // one is silenced instead.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            recording().retryingBusyStart(appRecording = { openRecordings.any })
        } else {
            recording()
        }

    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    private fun recording(): Flow<FloatArray> = flow {
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            throw AudioRecorderException.PermissionMissing()
        }
        val inputs = skippedInputs.usable(allInputs)
        val (record, rate, input, format) = open(inputs)
        val opened = configFor(rate)
        // A switch to another input keeps the session's rate and format, so its chunk size too.
        val reader = FallbackReader(
            first = begin(record, input, format, opened.chunkSize),
            firstInput = input,
            inputs = inputs,
            sampleRate = rate,
            skipped = skippedInputs,
            open = { next ->
                Log.w(TAG, "$activeInput recorded only zeros from its first sample: trying $next")
                tryBuild(format, rate, next)?.let { begin(it, next, format, opened.chunkSize) }
            },
            release = { it.end() },
        )
        openRecordings.opened()
        try {
            config = opened
            val ultrasound = if (filtersUltrasound) UltrasoundFilter(rate) else null
            val pool = Array(POOL_SIZE) { FloatArray(opened.chunkSize) }
            var next = 0
            while (true) {
                val chunk = pool[next]
                next = (next + 1) % POOL_SIZE
                reader.fill(chunk)
                // After the reader, which tells a dead input by its exact zeros.
                ultrasound?.process(chunk, 0, chunk.size)
                emit(chunk)
            }
        } finally {
            activeInput = null
            try {
                reader.close()
            } finally {
                openRecordings.closed()
            }
        }
    }
        // The collector holds 1 chunk, the channel up to CHANNEL_CAPACITY and the reader fills 1
        // more, so a pool of CHANNEL_CAPACITY + 2 arrays is never overwritten while still in use.
        .buffer(CHANNEL_CAPACITY)
        .flowOn(readDispatcher)

    private fun configFor(rate: Int): AudioConfig =
        if (chunkSize == null) AudioConfig.forSampleRate(rate) else AudioConfig(rate, chunkSize)

    /**
     * Opens the first of [inputs] that initializes, in the format and at the rate that worked last
     * first, then at the device's other rates, best first; the other format only once none
     * opened in this one.
     */
    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    private fun open(inputs: List<AudioInput>): OpenedMic<AudioRecord> {
        val order = rates.order()
        val current = order.firstRate
        val currentFormat = order.first
        val formatsTried = order.formats
        val ratesTried = { f: SampleFormat -> order.rates.getValue(f) }
        var lastFailure: Exception? = null
        val opened = openFirst(formatsTried, ratesTried, inputs) { f, rate, input ->
            tryBuild(f, rate, input) { lastFailure = it }
        } ?: throw AudioRecorderException.InitializationFailed(
            "No audio input could be opened (tried $inputs at ${formatsTried.associateWith(ratesTried)} Hz)",
            lastFailure,
        )
        if (opened.format != currentFormat) Log.i(TAG, "No input opened in $currentFormat: recording in ${opened.format}")
        if (opened.sampleRate != current) Log.i(TAG, "No input opened at $current Hz: recording at ${opened.sampleRate} Hz")
        rates.opened(opened.format, opened.sampleRate)
        return opened
    }

    /**
     * An initialized [AudioRecord] for [input] at [rate] in [format], or null when the phone
     * refuses that combination ([onFailure] gets why, when Android said). A missing permission
     * throws.
     */
    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    private fun tryBuild(
        format: SampleFormat,
        rate: Int,
        input: AudioInput,
        onFailure: (Exception) -> Unit = {},
    ): AudioRecord? {
        val record = try {
            build(format, rate, input)
        } catch (e: SecurityException) {
            throw AudioRecorderException.PermissionMissing(e)
        } catch (e: UnsupportedOperationException) {
            onFailure(e)
            return null
        } catch (e: IllegalArgumentException) {
            onFailure(e)
            return null
        }
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return null
        }
        // Keep a Bluetooth headset's call-quality mic out of the way (null = Android decides).
        InputDeviceSelector.preferredInput(audioManager)?.let { record.setPreferredDevice(it) }
        return record
    }

    /**
     * Starts recording [record], follows Android's silencing of it and switches off the speech
     * effects on it; [input] becomes [activeInput]. Releases it if it can't start (the microphone
     * is busy). [record] records in [format]; reads ask for at most [chunkSize] samples.
     */
    private fun begin(record: AudioRecord, input: AudioInput, format: SampleFormat, chunkSize: Int): RecordInput {
        val mic = RecordInput(record, format, chunkSize)
        try {
            mic.watch()
            start(record)
            mic.checkSilenced()
            val effects = mic.switchOffEffects()
            if (loggedEffects.first(input)) Log.i(TAG, "Speech effects on $input: ${effects.summary()}")
        } catch (e: Throwable) {
            mic.end()
            throw e
        }
        activeInput = input
        return mic
    }

    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    private fun build(format: SampleFormat, rate: Int, input: AudioInput): AudioRecord {
        val minBytes = AudioRecord.getMinBufferSize(rate, CHANNEL_MASK, format.encoding)
        // Room for a few chunks, so a late collector doesn't make AudioRecord drop samples.
        val bufferBytes = maxOf(minBytes, configFor(rate).chunkSize * format.bytesPerSample * BUFFERED_CHUNKS)
        return AudioRecord.Builder()
            .setAudioSource(input.androidSource)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(rate)
                    .setChannelMask(CHANNEL_MASK)
                    .setEncoding(format.encoding)
                    .build(),
            )
            .setBufferSizeInBytes(bufferBytes)
            .build()
    }

    /** Before Android 10, a mic held by another app makes recording fail to start. */
    private fun start(record: AudioRecord) {
        try {
            record.startRecording()
        } catch (e: IllegalStateException) {
            throw AudioRecorderException.MicrophoneBusy(cause = e)
        }
        if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            throw AudioRecorderException.MicrophoneBusy()
        }
    }

    /**
     * An open [AudioRecord] as [ChunkReader] sees it. From Android 10 the microphone is shared: an
     * app with priority (a call, an assistant, another recorder in front) silences us with zeros
     * instead of making reads fail, which is "busy" for a tuner. Android reports it to a
     * [SilencingCallback], which only sets a flag, so the read loop pays one volatile read.
     * A 16-bit recording reads through [Pcm16Reads], its arrays made here, once per recording.
     */
    private inner class RecordInput(
        private val record: AudioRecord,
        format: SampleFormat,
        chunkSize: Int,
    ) : MicInput {

        private val pcm16: Pcm16Reads? = if (format == SampleFormat.PCM_16BIT) Pcm16Reads(chunkSize) else null
        private val readShorts = ShortReads { buffer, offset, count ->
            record.read(buffer, offset, count, AudioRecord.READ_BLOCKING)
        }

        @Volatile
        var silenced = false

        // The speech effects held off while this recording runs, let go in end().
        private var effects: SpeechEffectsOff? = null

        private val callback: SilencingCallback? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) SilencingCallback(record.audioSessionId, this) else null

        override val isSilenced: Boolean get() = silenced

        override fun read(buffer: FloatArray, offset: Int, count: Int): Int =
            pcm16?.read(buffer, offset, count, readShorts)
                ?: record.read(buffer, offset, count, AudioRecord.READ_BLOCKING)

        /** Starts following Android's silencing; callbacks come on the main thread, where they only set the flag. */
        fun watch() {
            callback?.let { audioManager.registerAudioRecordingCallback(it, null) }
        }

        /** Once recording: whether Android silences it from the start. */
        fun checkSilenced() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && record.activeRecordingConfiguration?.isClientSilenced == true) {
                silenced = true
            }
        }

        /**
         * Once recording: switches off the speech effects a maker attached to it (they exist from
         * the moment the recording is made; started, any attached on start are there too).
         */
        fun switchOffEffects(): SpeechEffectsOff =
            SpeechEffectsOff.switchOff(AndroidSpeechEffects, record.audioSessionId).also { effects = it }

        fun unwatch() {
            callback?.let { runCatching { audioManager.unregisterAudioRecordingCallback(it) } }
        }

        /** Stops following, lets go of the effects, stops recording and lets go of the microphone. */
        fun end() {
            unwatch()
            effects?.release()
            effects = null
            if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) record.stop()
            record.release()
        }
    }

    /** Copies Android's "silenced" for the recording with [sessionId] to [input]. */
    @RequiresApi(Build.VERSION_CODES.Q)
    private class SilencingCallback(private val sessionId: Int, private val input: RecordInput) :
        AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>) {
            for (config in configs) {
                if (config.clientAudioSessionId == sessionId) input.silenced = config.isClientSilenced
            }
        }
    }

    companion object {
        /**
         * The inputs found to record nothing at all on this phone, for every recorder in the app
         * (the tuner's, the metronome's Listen, ear training's) until the app's process ends.
         */
        internal val skippedInputs = SkippedInputs()

        /**
         * The recordings every recorder in the app holds open now: before Android 10 a busy start waits for them, not
         * for another app ([retryingBusyStart]).
         */
        internal val openRecordings = OpenRecordings()

        /** The inputs whose speech effects were logged, once each for the app's life. */
        internal val loggedEffects = LoggedOnce()

        private const val TAG = "AudioRecorder"

        /** The name of each recorder's read thread. */
        internal const val READ_THREAD_NAME = "AudioRecorder"

        private const val CHANNEL_MASK = AudioFormat.CHANNEL_IN_MONO
        private const val CHANNEL_CAPACITY = 2
        private const val POOL_SIZE = CHANNEL_CAPACITY + 2
        private const val BUFFERED_CHUNKS = 4
    }
}

/** The `AudioFormat` encoding an `AudioRecord` is asked for in this format. */
private val SampleFormat.encoding: Int
    get() = when (this) {
        SampleFormat.FLOAT -> AudioFormat.ENCODING_PCM_FLOAT
        SampleFormat.PCM_16BIT -> AudioFormat.ENCODING_PCM_16BIT
    }
