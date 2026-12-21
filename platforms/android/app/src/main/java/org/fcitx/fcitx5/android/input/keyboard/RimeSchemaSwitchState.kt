/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.input.keyboard

/** Main-thread feedback for the latest queued switch in the current input session. */
internal class RimeSchemaSwitchState {
    class Request internal constructor(val inputSession: Long)

    private var pending: Request? = null

    fun begin(inputSession: Long): Request = Request(inputSession).also { pending = it }

    fun isPending(inputSession: Long): Boolean = pending?.inputSession == inputSession

    fun finish(request: Request): Boolean {
        if (pending !== request) return false
        pending = null
        return true
    }
}
