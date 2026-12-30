package com.zeng133.mtkclientmobile

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class TermuxCommandResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = intent.getBundleExtra(RESULT_BUNDLE_KEY) ?: return
        val executionId = intent.getIntExtra(EXTRA_EXECUTION_ID, -1)
        val preferences = context.getSharedPreferences("mtkclient_mobile", Context.MODE_PRIVATE)

        preferences.edit()
            .putInt("termux_result_execution_id", executionId)
            .putLong("termux_result_timestamp", System.currentTimeMillis())
            .putInt("termux_result_exit_code", result.getInt("exitCode", -1))
            .putInt("termux_result_error", result.getInt("err", -1))
            .putString("termux_result_errmsg", result.getString("errmsg").orEmpty())
            .putString("termux_result_stderr", result.getString("stderr").orEmpty().takeLast(6000))
            .putString("termux_result_stdout", result.getString("stdout").orEmpty().takeLast(6000))
            .apply()
    }

    companion object {
        const val EXTRA_EXECUTION_ID = "mtk_execution_id"
        private const val RESULT_BUNDLE_KEY = "result"
    }
}
