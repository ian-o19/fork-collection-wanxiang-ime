/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.input

import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import kotlinx.coroutines.flow.MutableStateFlow
import org.fcitx.fcitx5.android.FcitxApplication
import org.fcitx.fcitx5.android.core.FcitxKeyMapping
import org.fcitx.fcitx5.android.core.KeyStates
import org.fcitx.fcitx5.android.core.KeySym
import org.fcitx.fcitx5.android.input.cursor.CursorTracker
import org.fcitx.fcitx5.android.testing.FcitxDaemonTestDelegate
import org.fcitx.fcitx5.android.testing.FcitxDaemonTestShadow
import org.fcitx.fcitx5.android.ui.main.settings.behavior.editor.EditorApplicationShadow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = FcitxApplication::class,
    shadows = [EditorApplicationShadow::class, StatisticsInputConnectionShadow::class, FcitxDaemonTestShadow::class])
class DeploymentInputTest {
    private lateinit var service: FcitxInputMethodService
    private val mode = MutableStateFlow(true)
    private val operations = mutableListOf<String>()

    @Before fun openEditor() {
        FcitxDaemonTestShadow.install(object : FcitxDaemonTestDelegate {
            override fun requireInputSession() = false
            // Unexpected key admission fails the test before any queued action can run.
        })
        service = Robolectric.buildService(FcitxInputMethodService::class.java).get()
        ReflectionHelpers.setField(service, "deploymentInputState", mode)
        ReflectionHelpers.getField<CursorTracker>(service, "selection").resetTo(0, 0)
        service.editorSession.start(EditorSessionTracker.Editor("editor", 1, InputType.TYPE_CLASS_TEXT, 0), false)
        StatisticsInputConnectionShadow.editorInfo = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            privateImeOptions = FcitxInputMethodService.DeleteSurroundingFlag
        }
        StatisticsInputConnectionShadow.connection =
            object : BaseInputConnection(View(RuntimeEnvironment.getApplication()), false) {
                override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                    operations += "text:$text"
                    return true
                }

                override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean {
                    operations += "delete:$beforeLength:$afterLength"
                    return true
                }

                override fun performEditorAction(editorAction: Int): Boolean {
                    operations += "action:$editorAction"
                    return true
                }

                override fun sendKeyEvent(event: KeyEvent): Boolean {
                    operations += "key:${event.keyCode}:${event.action}"
                    return true
                }
            }
    }

    @After fun closeEditor() {
        StatisticsInputConnectionShadow.connection = null
        StatisticsInputConnectionShadow.editorInfo = null
        FcitxDaemonTestShadow.reset()
    }

    @Test fun softKeysEditInOrderWithoutAnEngineConnection() {
        service.sendKeyboardKey("a", KeyStates.Virtual, 0, up = false)
        service.sendKeyboardKey("a", KeyStates.Virtual, 0, up = true)
        service.sendKeyboardKey(KeySym(FcitxKeyMapping.FcitxKey_space), KeyStates.Virtual)
        service.sendKeyboardKey(KeySym(FcitxKeyMapping.FcitxKey_BackSpace), KeyStates.Virtual)
        assertTrue(service.commitKeyboardTextDuringDeployment("9!"))
        service.sendKeyboardKey(KeySym(FcitxKeyMapping.FcitxKey_Return), KeyStates.Virtual)

        assertEquals(listOf("text:a", "text: ", "delete:1:0", "text:9!", "action:${EditorInfo.IME_ACTION_SEARCH}"),
            operations)
        service.editorSession.end()
        service.sendKeyboardKey("z", KeyStates.Virtual, 0, up = false)
        assertEquals(5, operations.size)
    }

    private fun setInputType(inputType: Int) {
        checkNotNull(StatisticsInputConnectionShadow.editorInfo).inputType = inputType
        service.editorSession.start(EditorSessionTracker.Editor("editor", 1, inputType, 0), false)
    }

    private fun tapNumpadMacro(keyCode: Int) {
        val editor = checkNotNull(service.editorSession.capture())
        val virtualDigit = service.shouldUseVirtualNumpadMacroTap(keyCode)
        service.sendSimulatedKeyEvent(
            keyCode, 0, KeyEvent.ACTION_DOWN, fromMacro = true, virtualNumpadDigit = virtualDigit,
        )
        service.releaseMacroKey(keyCode, 0, editor, cancelled = false, virtualNumpadDigit = virtualDigit)
    }

    @Test fun numberAndPhoneEditorsReceiveNumpadMacroDigitsOnceAsText() {
        val digits = 0..9
        for (inputType in listOf(
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL,
            InputType.TYPE_CLASS_PHONE,
        )) {
            setInputType(inputType)
            for (digit in digits) {
                val keyCode = KeyEvent.KEYCODE_NUMPAD_0 + digit
                assertTrue(service.shouldUseVirtualNumpadMacroTap(keyCode))
                tapNumpadMacro(keyCode)
            }
        }
        val expected = digits.map { "text:$it" }
        assertEquals(expected + expected, operations)
    }

    @Test fun textEditorsAndModifiedNumpadMacrosKeepKeyEvents() {
        val keyCode = KeyEvent.KEYCODE_NUMPAD_1
        assertFalse(service.shouldUseVirtualNumpadMacroTap(keyCode))
        tapNumpadMacro(keyCode)

        setInputType(InputType.TYPE_CLASS_NUMBER)
        assertFalse(service.shouldUseVirtualNumpadMacroTap(KeyEvent.KEYCODE_NUMPAD_DOT))
        ReflectionHelpers.setField(service, "simulatedCtrlPressedCount", 1)
        assertFalse(service.shouldUseVirtualNumpadMacroTap(keyCode))
        tapNumpadMacro(keyCode)

        val expected = listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).map { "key:$keyCode:$it" }
        assertEquals(expected + expected, operations)
    }

    @Test fun hardwareReleaseKeepsItsDirectRouteAcrossHandoff() {
        val code = KeyEvent.KEYCODE_A
        fun forward(action: Int): Boolean = ReflectionHelpers.callInstanceMethod(service, "forwardDeploymentHardwareKey",
            ClassParameter.from(KeyEvent::class.java, KeyEvent(action, code)))

        assertTrue(forward(KeyEvent.ACTION_DOWN))
        mode.value = false
        ReflectionHelpers.setField(service, "deploymentInputActive", false)
        assertTrue(forward(KeyEvent.ACTION_UP))
        assertEquals(listOf("key:$code:${KeyEvent.ACTION_DOWN}", "key:$code:${KeyEvent.ACTION_UP}"), operations)
    }
}
