package com.sweak.qralarm.features.disable_alarm_scanner

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sweak.qralarm.core.domain.alarm.Alarm
import com.sweak.qralarm.core.domain.alarm.CodePolicy
import com.sweak.qralarm.core.domain.alarm.ScanSequence
import com.sweak.qralarm.core.domain.alarm.AlarmsRepository
import com.sweak.qralarm.core.domain.alarm.DismissAlarm
import com.sweak.qralarm.core.ui.components.code_scanner.CodeScannerCamera
import com.sweak.qralarm.core.ui.components.code_scanner.CodeScannerCameraInitializationException
import com.sweak.qralarm.core.ui.components.code_scanner.analyzer.CodeDetector
import com.sweak.qralarm.core.ui.components.code_scanner.analyzer.ZXingCodeAnalyzer
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

@HiltViewModel(assistedFactory = DisableAlarmScannerViewModel.Factory::class)
class DisableAlarmScannerViewModel @AssistedInject constructor(
    @Assisted private val idOfAlarm: Long,
    @Assisted private val isDisablingBeforeAlarmFired: Boolean,
    private val alarmsRepository: AlarmsRepository,
    private val dismissAlarm: DismissAlarm,
    private val codeScannerCamera: CodeScannerCamera
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(
            idOfAlarm: Long,
            isDisablingBeforeAlarmFired: Boolean
        ): DisableAlarmScannerViewModel
    }

    private lateinit var alarm: Alarm

    private lateinit var sequence: ScanSequence
    private var shouldScan = true

    private var cameraJob: Job? = null

    private var _state = MutableStateFlow(DisableAlarmScannerScreenState())
    val state = _state.asStateFlow()

    private val backendEventsChannel = Channel<DisableAlarmScannerScreenBackendEvent>()
    val backendEvents = backendEventsChannel.receiveAsFlow()

    private var lastWrongCodeWarningMillis = 0L
    private val wrongCodeWarningDelayMillis = 3000L

    init {
        viewModelScope.launch {
            alarmsRepository.getAlarm(alarmId = idOfAlarm)?.let {
                sequence = CodePolicy.sequence(it)
                alarm = it
                CodePolicy.scanning = sequence.title

                _state.update { currentState ->
                    currentState.copy(codeName = sequence.title)
                }
            }
        }
    }

    override fun onCleared() {
        CodePolicy.scanning = null
        super.onCleared()
    }

    fun onEvent(event: DisableAlarmScannerScreenUserEvent) {
        when (event) {
            is DisableAlarmScannerScreenUserEvent.InitializeCamera -> {
                val previousCameraJob = cameraJob
                cameraJob = viewModelScope.launch {
                    previousCameraJob?.cancelAndJoin()

                    try {
                        codeScannerCamera.run(
                            context = event.appContext,
                            lifecycleOwner = event.lifecycleOwner,
                            windowInfo = event.windowInfo,
                            analyzer = getCodeAnalyzer(),
                            onSurfaceRequest = { surfaceRequest ->
                                _state.update { currentState ->
                                    currentState.copy(surfaceRequest = surfaceRequest)
                                }
                            }
                        )
                    } catch (_: CodeScannerCameraInitializationException) {
                        backendEventsChannel.send(
                            DisableAlarmScannerScreenBackendEvent.CameraInitializationError
                        )
                    }
                }
            }

            is DisableAlarmScannerScreenUserEvent.ToggleFlash -> {
                codeScannerCamera.toggleTorch()?.let { flashEnabled ->
                    _state.update { currentState ->
                        currentState.copy(isFlashEnabled = flashEnabled)
                    }
                }
            }

            else -> { /* no-op */
            }
        }
    }

    private fun getCodeAnalyzer(): ZXingCodeAnalyzer {
        return ZXingCodeAnalyzer(getBarcodeDetector())
    }

    private fun getBarcodeDetector(): CodeDetector =
        object : CodeDetector {
            override fun onCodeFound(codeValue: String, hasStrongErrorCorrection: Boolean) {
                viewModelScope.launch {
                    if (!shouldScan || !::alarm.isInitialized) return@launch
                    when (sequence.accept(codeValue)) {
                        ScanSequence.Result.COMPLETE -> {
                            shouldScan = false
                            dismissAlarmWithCode(sequence.values.firstOrNull() ?: codeValue)
                        }
                        ScanSequence.Result.NEXT -> {
                            CodePolicy.scanning = sequence.title
                            _state.update {
                                it.copy(codeName = sequence.title, shouldShowIncorrectCodeWarning = false)
                            }
                        }
                        ScanSequence.Result.WRONG -> showIncorrectCodeWarning()
                        ScanSequence.Result.REPEATED -> Unit
                    }
                }
            }

            override fun onError(exception: Exception) {
                Log.e("BarcodeDetector", exception.toString())
            }
        }

    private suspend fun dismissAlarmWithCode(scannedCodeText: String) {
        dismissAlarm(
            alarmId = alarm.alarmId,
            reason = if (isDisablingBeforeAlarmFired) {
                DismissAlarm.Reason.CodeScannedBeforeAlarmFired
            } else {
                DismissAlarm.Reason.CodeScanned
            }
        )

        sendCorrectCodeScannedConfirmation(scannedCodeText)
    }

    private suspend fun sendCorrectCodeScannedConfirmation(scannedCodeText: String) {
        backendEventsChannel.send(
            DisableAlarmScannerScreenBackendEvent.CorrectCodeScanned(
                uriStringToOpen =
                    if (alarm.isOpenCodeLinkEnabled && !sequence.travel) scannedCodeText else null
            )
        )
    }

    private suspend fun showIncorrectCodeWarning() = coroutineScope {
        val currentTimeInMillis = System.currentTimeMillis()

        if (currentTimeInMillis - lastWrongCodeWarningMillis > wrongCodeWarningDelayMillis) {
            _state.update { currentState ->
                currentState.copy(shouldShowIncorrectCodeWarning = true)
            }

            lastWrongCodeWarningMillis = currentTimeInMillis

            launch {
                delay(2500.milliseconds)

                _state.update { currentState ->
                    currentState.copy(shouldShowIncorrectCodeWarning = false)
                }
            }
        }
    }
}
