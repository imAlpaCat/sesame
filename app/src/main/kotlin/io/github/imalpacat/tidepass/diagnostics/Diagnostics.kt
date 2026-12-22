package io.github.imalpacat.tidepass.diagnostics

import android.util.Log
import io.github.imalpacat.tidepass.BuildConfig
import io.github.imalpacat.tidepass.core.flow.FlowLog
import io.github.imalpacat.tidepass.core.privacy.Redactor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class DiagnosticLine(val wallMillis: Long, val step: String, val detail: String)

/** A short in-memory trace of recent runs. Redacted on the way in, never written to disk, gone on restart. */
class Diagnostics : FlowLog {
    private val mutable = MutableStateFlow<List<DiagnosticLine>>(emptyList())
    val lines: StateFlow<List<DiagnosticLine>> = mutable.asStateFlow()

    override fun note(step: String, detail: String) {
        val line = DiagnosticLine(System.currentTimeMillis(), step, Redactor.redact(detail))
        mutable.update { (it + line).takeLast(MAX_LINES) }
        if (BuildConfig.DEBUG) Log.i("Tidepass", "${line.step}: ${line.detail}")
    }

    fun clear() {
        mutable.value = emptyList()
    }

    private companion object {
        const val MAX_LINES = 120
    }
}
