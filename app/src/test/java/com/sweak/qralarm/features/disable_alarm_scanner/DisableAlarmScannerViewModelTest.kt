package com.sweak.qralarm.features.disable_alarm_scanner

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.SurfaceRequest
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isInstanceOf
import assertk.assertions.isSameInstanceAs
import com.sweak.qralarm.core.domain.alarm.AlarmsRepository
import com.sweak.qralarm.core.domain.alarm.DismissAlarm
import com.sweak.qralarm.core.domain.fixture.alarm
import com.sweak.qralarm.core.ui.components.code_scanner.CodeScannerCamera
import com.sweak.qralarm.core.ui.components.code_scanner.CodeScannerCameraInitializationException
import com.sweak.qralarm.core.ui.components.code_scanner.analyzer.ZXingCodeAnalyzer
import com.sweak.qralarm.fixture.MainDispatcherRule
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import com.sweak.qralarm.core.domain.alarm.Code
import io.mockk.coVerify
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DisableAlarmScannerViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val alarmsRepository = mockk<AlarmsRepository> {
        coEvery { getAlarm(ALARM_ID) } returns alarm().copy(alarmId = ALARM_ID)
    }
    private val codeScannerCamera = mockk<CodeScannerCamera>()

    private fun viewModel() = DisableAlarmScannerViewModel(
        idOfAlarm = ALARM_ID,
        isDisablingBeforeAlarmFired = false,
        alarmsRepository = alarmsRepository,
        dismissAlarm = mockk<DismissAlarm>(),
        codeScannerCamera = codeScannerCamera
    )

    private fun initializeCamera(viewModel: DisableAlarmScannerViewModel) {
        viewModel.onEvent(
            DisableAlarmScannerScreenUserEvent.InitializeCamera(
                appContext = mockk(),
                lifecycleOwner = mockk(),
                windowInfo = mockk()
            )
        )
    }

    private fun TestScope.collectBackendEvents(
        viewModel: DisableAlarmScannerViewModel
    ): List<DisableAlarmScannerScreenBackendEvent> {
        val backendEvents = mutableListOf<DisableAlarmScannerScreenBackendEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.backendEvents.collect { backendEvents.add(it) }
        }
        return backendEvents
    }

    @Test
    fun `given the camera works, when it is initialized, then the preview is shown`() =
        runTest {
            // Given
            val surfaceRequest = mockk<SurfaceRequest>()
            coEvery {
                codeScannerCamera.run(any(), any(), any(), any(), any())
            } coAnswers {
                arg<(SurfaceRequest) -> Unit>(4).invoke(surfaceRequest)
                awaitCancellation()
            }
            val viewModel = viewModel()
            val backendEvents = collectBackendEvents(viewModel)

            // When
            initializeCamera(viewModel)

            // Then
            assertThat(viewModel.state.value.surfaceRequest).isSameInstanceAs(surfaceRequest)
            assertThat(backendEvents).containsExactly()
        }

    @Test
    fun `given the camera fails, when it is initialized, then the error is sent`() =
        runTest {
            // Given
            coEvery {
                codeScannerCamera.run(any(), any(), any(), any(), any())
            } throws CodeScannerCameraInitializationException(IllegalArgumentException())
            val viewModel = viewModel()
            val backendEvents = collectBackendEvents(viewModel)

            // When
            initializeCamera(viewModel)

            // Then
            assertThat(backendEvents).containsExactly(
                DisableAlarmScannerScreenBackendEvent.CameraInitializationError
            )
        }

    @Test
    fun `when the camera is initialized, then codes are read with ZXing`() =
        runTest {
            // Given
            val analyzer = slot<ImageAnalysis.Analyzer>()
            coEvery {
                codeScannerCamera.run(any(), any(), any(), capture(analyzer), any())
            } coAnswers { awaitCancellation() }

            // When
            initializeCamera(viewModel())

            // Then
            assertThat(analyzer.captured).isInstanceOf<ZXingCodeAnalyzer>()
        }

    @Test
    fun `given a running camera, when toggling the flash, then the state follows the torch`() =
        runTest {
            // Given
            every { codeScannerCamera.toggleTorch() } returnsMany listOf(true, false)
            val viewModel = viewModel()

            // When
            val flashStates = List(2) {
                viewModel.onEvent(DisableAlarmScannerScreenUserEvent.ToggleFlash)
                viewModel.state.value.isFlashEnabled
            }

            // Then
            assertThat(flashStates).isEqualTo(listOf(true, false))
        }

    @Test
    fun `given no running camera, when toggling the flash, then nothing happens`() =
        runTest {
            // Given
            every { codeScannerCamera.toggleTorch() } returns null
            val viewModel = viewModel()

            // When
            viewModel.onEvent(DisableAlarmScannerScreenUserEvent.ToggleFlash)

            // Then
            assertThat(viewModel.state.value.isFlashEnabled).isFalse()
        }

    @Test
    fun firstCodeDoesNotDismissRingingAlarmEvenAcrossRepeatedFrames() = runTest {
        val analyzer = slot<ImageAnalysis.Analyzer>()
        coEvery { codeScannerCamera.run(any(), any(), any(), capture(analyzer), any()) } coAnswers {
            awaitCancellation()
        }
        coEvery { alarmsRepository.getAlarm(ALARM_ID) } returns
            alarm(isAlarmRunning = true, assignedCode = Code(1, "bedroom", "Habitación")).copy(
                alarmId = ALARM_ID, additionalCodes = listOf(Code(2, "123456", "Café"))
            )
        val dismiss = mockk<DismissAlarm>()
        coEvery { dismiss(ALARM_ID, DismissAlarm.Reason.CodeScanned) } returns DismissAlarm.Result.Finished
        val vm = DisableAlarmScannerViewModel(ALARM_ID, false, alarmsRepository, dismiss, codeScannerCamera)
        val events = collectBackendEvents(vm)
        initializeCamera(vm)
        fun frame(value: String, format: BarcodeFormat) {
            val image = MultiFormatWriter().encode(value, format, 320, 320)
            val bytes = ByteArray(320 * 320) { if (image[it % 320, it / 320]) 0 else -1 }
            (analyzer.captured as ZXingCodeAnalyzer).analyse(bytes, 320, 320, 0, 0, 320, 320)
        }
        repeat(3) { frame("bedroom", BarcodeFormat.QR_CODE) }
        assertThat(vm.state.value.codeName).isEqualTo("2 de 2 · Café")
        coVerify(exactly = 0) { dismiss(any(), any()) }
        assertThat(events).containsExactly()
        repeat(2) { frame("123456", BarcodeFormat.CODE_128) }
        coVerify(exactly = 1) { dismiss(ALARM_ID, DismissAlarm.Reason.CodeScanned) }
        assertThat(events.size).isEqualTo(1)
    }

    private companion object {
        const val ALARM_ID = 1L
    }
}
