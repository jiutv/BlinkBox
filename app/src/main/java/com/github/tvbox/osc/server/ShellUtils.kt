package com.github.tvbox.osc.server

import java.io.BufferedReader
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStreamReader

/**
 * @author pj567
 * @date :2021/1/4
 * @description:
 */
class ShellUtils private constructor() {

    /**
     * 运行结果
     * result: 0 means normal, else means error (same as linux shell)
     * successMsg: command success message
     * errorMsg: command error message
     *
     * @author Trinea 2013-5-16
     */
    class CommandResult(
        var result: Int,
        var successMsg: String?,
        var errorMsg: String?
    ) {
        constructor(result: Int) : this(result, null, null)

        override fun toString(): String {
            return "CommandResult{result=$result, successMsg='$successMsg', errorMsg='$errorMsg'}"
        }
    }

    companion object {
        const val COMMAND_SU = "su"
        const val COMMAND_SH = "sh"
        const val COMMAND_EXIT = "exit\n"
        const val COMMAND_LINE_END = "\n"

        /**
         * 查看是否有了root权限
         */
        @JvmStatic
        fun checkRootPermission(): Boolean {
            return execCommand("echo root", true, false).result == 0
        }

        /**
         * 执行shell命令，默认返回结果
         */
        @JvmStatic
        fun execCommand(command: String, isRoot: Boolean): CommandResult {
            return execCommand(arrayOf(command), isRoot, true)
        }

        @JvmStatic
        fun execCommand(commands: List<String>?, isRoot: Boolean): CommandResult {
            return execCommand(commands?.toTypedArray(), isRoot, true)
        }

        @JvmStatic
        fun execCommand(commands: Array<String>?, isRoot: Boolean): CommandResult {
            return execCommand(commands, isRoot, true)
        }

        @JvmStatic
        fun execCommand(command: String, isRoot: Boolean, isNeedResultMsg: Boolean): CommandResult {
            return execCommand(arrayOf(command), isRoot, isNeedResultMsg)
        }

        @JvmStatic
        fun execCommand(commands: List<String>?, isRoot: Boolean, isNeedResultMsg: Boolean): CommandResult {
            return execCommand(commands?.toTypedArray(), isRoot, isNeedResultMsg)
        }

        /**
         * execute shell commands
         *
         * @param commands command array
         * @return if isNeedResultMsg=false, successMsg and errorMsg are null.
         * if result=-1, there maybe some exception.
         */
        @JvmStatic
        fun execCommand(
            commands: Array<String>?,
            isRoot: Boolean,
            isNeedResultMsg: Boolean
        ): CommandResult {
            var result = -1
            if (commands == null || commands.isEmpty()) {
                return CommandResult(result, null, null)
            }
            var process: Process? = null
            var successResult: BufferedReader? = null
            var errorResult: BufferedReader? = null
            var successMsg: StringBuilder? = null
            var errorMsg: StringBuilder? = null
            var os: DataOutputStream? = null
            try {
                process = Runtime.getRuntime().exec(if (isRoot) COMMAND_SU else COMMAND_SH)
                os = DataOutputStream(process.outputStream)
                for (command in commands) {
                    if (command.isNullOrEmpty()) continue
                    os.write(command.toByteArray())
                    os.writeBytes(COMMAND_LINE_END)
                    os.flush()
                }
                os.writeBytes(COMMAND_EXIT)
                os.flush()
                result = process.waitFor()
                if (isNeedResultMsg) {
                    successMsg = StringBuilder()
                    errorMsg = StringBuilder()
                    successResult = BufferedReader(InputStreamReader(process.inputStream))
                    errorResult = BufferedReader(InputStreamReader(process.errorStream))
                    var s: String?
                    while (successResult!!.readLine().also { s = it } != null) {
                        successMsg.append(s)
                    }
                    while (errorResult!!.readLine().also { s = it } != null) {
                        errorMsg.append(s)
                    }
                }
            } catch (e: IOException) {
                e.printStackTrace()
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                try {
                    os?.close()
                    successResult?.close()
                    errorResult?.close()
                } catch (e: IOException) {
                    e.printStackTrace()
                }
                process?.destroy()
            }
            return CommandResult(
                result,
                if (successMsg == null) null else successMsg.toString(),
                if (errorMsg == null) null else errorMsg.toString()
            )
        }
    }
}
