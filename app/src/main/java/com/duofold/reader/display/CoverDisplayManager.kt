package com.duofold.reader.display

import android.app.Activity
import android.app.Presentation
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.view.Display
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.ContextCompat
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.window.area.WindowAreaCapability
import androidx.window.area.WindowAreaController
import androidx.window.area.WindowAreaInfo
import androidx.window.area.WindowAreaPresentationSessionCallback
import androidx.window.area.WindowAreaSessionPresenter
import androidx.window.core.ExperimentalWindowApi
import com.duofold.reader.model.LibraryBook
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object CoverDisplayStateHolder {
    var activeBook by mutableStateOf<LibraryBook?>(null)
    var currentPage by mutableIntStateOf(0)
    var totalPages by mutableIntStateOf(1)
}

/**
 * Manages projecting the current book cover onto the Galaxy Z Fold 7 / Fold 8 outer cover display.
 *
 * Strategy 1 (Official Android Foldable API): Jetpack WindowManager `WindowAreaController`
 * (`OPERATION_PRESENT_ON_AREA` / `RearDisplayPresentationSession`).
 * Strategy 2 (Multi-display fallback): `DisplayManager` secondary `Presentation` display.
 */
@OptIn(ExperimentalWindowApi::class)
class CoverDisplayManager(private val activity: ComponentActivity) {

    private val windowAreaController: WindowAreaController by lazy {
        WindowAreaController.getOrCreate()
    }

    private var rearDisplayInfo: WindowAreaInfo? = null
    private var activeSession: WindowAreaSessionPresenter? = null
    private var secondaryPresentation: CoverPresentation? = null

    private val _isPresenting = MutableStateFlow(false)
    val isPresenting: StateFlow<Boolean> = _isPresenting.asStateFlow()

    private val _hasRearDisplayCapability = MutableStateFlow(false)
    val hasRearDisplayCapability: StateFlow<Boolean> = _hasRearDisplayCapability.asStateFlow()

    private val _statusMessage = MutableStateFlow("Outer cover standby")
    val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

    fun updateWindowAreaInfos(infos: List<WindowAreaInfo>) {
        val rearInfo = infos.firstOrNull { it.type == WindowAreaInfo.Type.TYPE_REAR_FACING }
        rearDisplayInfo = rearInfo
        val cap = rearInfo?.getCapability(WindowAreaCapability.Operation.OPERATION_PRESENT_ON_AREA)
        val available = cap?.status == WindowAreaCapability.Status.WINDOW_AREA_STATUS_AVAILABLE ||
            cap?.status == WindowAreaCapability.Status.WINDOW_AREA_STATUS_ACTIVE
        _hasRearDisplayCapability.value = available || findSecondaryDisplay() != null

        if (!_isPresenting.value) {
            _statusMessage.value = when {
                available -> "Outer cover ready (Rear Display)"
                findSecondaryDisplay() != null -> "Secondary display detected"
                else -> "Preview mode (fold/rear display unavailable)"
            }
        }
    }

    fun updateBookState(book: LibraryBook?, currentPage: Int, totalPages: Int) {
        CoverDisplayStateHolder.activeBook = book
        CoverDisplayStateHolder.currentPage = currentPage
        CoverDisplayStateHolder.totalPages = totalPages
    }

    fun toggleCoverPresentation() {
        if (_isPresenting.value) {
            stopCoverPresentation()
        } else {
            startCoverPresentation()
        }
    }

    fun startCoverPresentation() {
        if (_isPresenting.value) return

        val info = rearDisplayInfo
        val cap = info?.getCapability(WindowAreaCapability.Operation.OPERATION_PRESENT_ON_AREA)
        if (info != null && (
                cap?.status == WindowAreaCapability.Status.WINDOW_AREA_STATUS_AVAILABLE ||
                    cap?.status == WindowAreaCapability.Status.WINDOW_AREA_STATUS_ACTIVE
                )
        ) {
            runCatching {
                windowAreaController.presentContentOnWindowArea(
                    token = info.token,
                    activity = activity,
                    executor = ContextCompat.getMainExecutor(activity),
                    windowAreaPresentationSessionCallback = object : WindowAreaPresentationSessionCallback {
                        override fun onSessionStarted(session: WindowAreaSessionPresenter) {
                            activeSession = session
                            _isPresenting.value = true
                            _statusMessage.value = "Cover active on outer display"
                            val composeView = ComposeView(session.context).apply {
                                setViewTreeLifecycleOwner(activity)
                                setViewTreeSavedStateRegistryOwner(activity)
                                setContent {
                                    CoverPresentationContent(
                                        book = CoverDisplayStateHolder.activeBook,
                                        currentPage = CoverDisplayStateHolder.currentPage,
                                        totalPages = CoverDisplayStateHolder.totalPages
                                    )
                                }
                            }
                            session.setContentView(composeView)
                        }

                        override fun onSessionEnded(t: Throwable?) {
                            activeSession = null
                            _isPresenting.value = false
                            _statusMessage.value = if (t != null) {
                                "Outer cover ended: ${t.localizedMessage ?: "unavailable"}"
                            } else {
                                "Outer cover paused"
                            }
                        }

                        override fun onContainerVisibilityChanged(isVisible: Boolean) {
                            if (isVisible) {
                                _statusMessage.value = "Cover active on outer display"
                            }
                        }
                    }
                )
                return
            }
        }

        // Fallback: Secondary Presentation Display (e.g. external / simulated / secondary cover display)
        val secondaryDisplay = findSecondaryDisplay()
        if (secondaryDisplay != null) {
            runCatching {
                val pres = CoverPresentation(activity, secondaryDisplay, activity)
                pres.show()
                secondaryPresentation = pres
                _isPresenting.value = true
                _statusMessage.value = "Cover active on secondary display"
            }.onFailure {
                _statusMessage.value = "Could not open secondary display: ${it.localizedMessage}"
            }
        } else {
            _statusMessage.value = "Outer display not exposed by system; use in-app preview"
        }
    }

    fun stopCoverPresentation() {
        runCatching { activeSession?.close() }
        activeSession = null
        runCatching { secondaryPresentation?.dismiss() }
        secondaryPresentation = null
        _isPresenting.value = false
        _statusMessage.value = "Outer cover paused"
    }

    private fun findSecondaryDisplay(): Display? {
        val dm = activity.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val presentationDisplays = dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
        if (presentationDisplays.isNotEmpty()) return presentationDisplays.first()
        return dm.displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
    }

    private class CoverPresentation(
        context: Context,
        display: Display,
        private val ownerActivity: ComponentActivity
    ) : Presentation(context, display) {
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            val composeView = ComposeView(context).apply {
                setViewTreeLifecycleOwner(ownerActivity)
                setViewTreeSavedStateRegistryOwner(ownerActivity)
                setContent {
                    CoverPresentationContent(
                        book = CoverDisplayStateHolder.activeBook,
                        currentPage = CoverDisplayStateHolder.currentPage,
                        totalPages = CoverDisplayStateHolder.totalPages
                    )
                }
            }
            setContentView(composeView)
        }
    }
}

class CoverDisplayActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CoverPresentationContent(
                book = CoverDisplayStateHolder.activeBook,
                currentPage = CoverDisplayStateHolder.currentPage,
                totalPages = CoverDisplayStateHolder.totalPages
            )
        }
    }
}
