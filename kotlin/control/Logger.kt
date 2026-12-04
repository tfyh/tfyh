/**
 * tools-for-your-hobby
 * https://www.tfyh.org
 * Copyright  2023-2025  Martin Glade
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License. You may obtain a copy of the License at
 * https://www.apache.org/licenses/LICENSE-2.0
 * Unless required by applicable law or agreed to in writing, software distributed under the License
 * is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express
 * or implied. See the License for the specific language governing permissions and limitations under
 * the License.
 */

package org.tfyh.control

import org.tfyh.data.Config
import org.tfyh.data.Formatter
import org.tfyh.data.ParserName
import org.tfyh.util.Language
import kotlin.time.Clock

class Logger(
    private val logName: String) {

    companion object {
        const val CACHE_PATH = "Log"
        const val INDENT = "...:...:...:...!...:...:...:...!"
    }

    private val logFileSize = 1048576
    private var log: MutableList<String> = mutableListOf()

    fun log(severity: LoggerSeverity, caller: String, message: String, level: Int = 0) {
        if (severity == LoggerSeverity.DEBUG && !Config.singleton().debug)
            return
        val now = Clock.System.now()
        val logLine = if (severity == LoggerSeverity.PERFORMANCE) {
            if (level < 32)
                INDENT.substring(0, level) + "$caller: $message"
            else
                "$INDENT$caller: $message"
        } else
            Formatter.format(now, ParserName.DATETIME, Language.EN) +
                "- $severity by $caller: $message"
        if (severity != LoggerSeverity.PERFORMANCE)
                println(logLine)
        log += logLine

        val localCache = Config.singleton().getLocalCache() ?: return
        val logStored = localCache.getItem(logName)
        if (logStored.length > logFileSize) {
            localCache.setItem("$CACHE_PATH/${logName}_previous", logStored)
            localCache.setItem("$CACHE_PATH/$logName", logLine)
        } else
            localCache.setItem("$CACHE_PATH/$logName", logStored + "\n" + logLine)
    }

    fun getCurrentLog(): String {
        val builder = StringBuilder()
        for (line in log)
            builder.append(line).append("\n")
        return builder.toString()
    }

    override fun toString() = logName
}