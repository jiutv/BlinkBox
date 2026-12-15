package com.github.tvbox.osc.server

import java.io.BufferedReader
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStreamReader
import java.util.List

/**
 * @author pj567
 * @date :2021/1/4
 * @description:
 */
class ShellUtils private constructor() {

    /**
     * 运行结果
     * <ul>
     * <li>{@link CommandResult#result} means result of command, 0 means normal,
     * else means error, same to excute in linux shell</li>
     * <li>{@link CommandResult#successMsg} means success message of command
     * result</li>
     * <li>{@link CommandResult#errorMsg} means error message of command result</li>
     * </ul>
     *
     * @author <a href="http://www.trinea.cn" target="_blank">Trinea</a>
     * 2013-5-16
     */
    class CommandResult {

        /**
         * 运行结果
         **/
        var result: Int
        /**
         * 运行成功结果
         **/
        var successMsg: String?
        /**
         * 运行失败结果
         **/
        var errorMsg: String?

        constructor(result: Int) {
            this.result = result
        }

        constructor(result: Int, successMsg: String?, errorMsg: String?) {
            this.result = result
            this.successMsg = successMsg
            this.errorMsg = errorMsg
        }

        override fun toString(): String {
            return "CommandResult{" +
                    "result=" + result +
                    ", successMsg='" + successMsg + '\''.toString() +
                    ", errorMsg='" + errorMsg + '\''.toString() +
                    '}'
        }
    }

    companion object {
        const val COMMAND_SU = "su"
        const val COMMAND_SH = "sh"
        const val COMMAND_EXIT = "exit\n"
        const val COMMAND_LINE_END = "\n"

        /**
         * 查看是否有了root权限
         *
         * @return
         */
        @JvmStatic
        fun checkRootPermission(): Boolean {
            return execCommand("echo root", true, false).result == 0
        }

        /**
         * 执行shell命令，默认返回结果
         *
         * @param command command
         * @return
         * @see ShellUtils.execCommand(String[], boolean, boolean)
         */
        @JvmStatic
        fun execCommand(command: String, isRoot: Boolean): CommandResult {
            return execCommand(arrayOf(command), isRoot, true)
        }

        /**
         * 执行shell命令，默认返回结果
         *
         * @param commands command list
         * @return
         * @see ShellUtils.execCommand(String[], boolean, boolean)
         */
        @JvmStatic
        fun execCommand(commands: List<String>?, isRoot: Boolean): CommandResult {
            return execCommand(if (commands == null) null else commands.toTypedArray(),
                    isRoot, true)
        }

        /**
         * 执行shell命令，默认返回结果
         *
         * @param commands command array
         * @return
         * @see ShellUtils.execCommand(String[], boolean, boolean)
         */
        @JvmStatic
        fun execCommand(commands: Array<String>?, isRoot: Boolean): CommandResult {
            return execCommand(commands, isRoot, true)
        }

        /**
         * execute shell command
         *
         * @param command         command
         * @param isNeedResultMsg whether need result msg
         * @return
         * @see ShellUtils.execCommand(String[], boolean, boolean)
         */
        @JvmStatic
        fun execCommand(command: String, isRoot: Boolean, isNeedResultMsg: Boolean): CommandResult {
            return execCommand(arrayOf(command), isRoot, isNeedResultMsg)
        }

        /**
         * execute shell commands
         *
         * @param commands command list
         * @return
         * @see ShellUtils.execCommand(String[], boolean, boolean)
         */
        @JvmStatic
        fun execCommand(commands: List<String>?, isRoot: Boolean, isNeedResultMsg: Boolean): CommandResult {
            return execCommand(if (commands == null) null else commands.toTypedArray(),
                    isRoot, isNeedResultMsg)
        }

        /**
         * execute shell commands
         *
         * @param commands command array
         * @return <ul>
         * <li>if isNeedResultMsg is false, {@link CommandResult#successMsg}
         * is null and {@link CommandResult#errorMsg} is null.</li>
         * <li>if {@link CommandResult#result} is -1, there maybe some
         * excepiton.</li>
         * </ul>
         */
        @JvmStatic
        fun execCommand(commands: Array<String>?, isRoot: Boolean, isNeedResultMsg: Boolean): CommandResult {
            var result = -1
            if (commands == null || commands.size == 0) {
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
                os = DataOutputStream(process!!.outputStream)
                for (command in commands) {
                    if (command == null) {
                        continue
                    }
                    os.write(command.toByteArray())
                    os.writeBytes(COMMAND_LINE_END)
                    os.flush()
                }
                os.writeBytes(COMMAND_EXIT)
                os.flush()
                result = process!!.waitFor()
                if (isNeedResultMsg) {
                    successMsg = StringBuilder()
                    errorMsg = StringBuilder()
                    successResult = BufferedReader(InputStreamReader(process!!.inputStream))
                    errorResult = BufferedReader(InputStreamReader(process!!.errorStream))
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
                    if (os != null) {
                        os.close()
                    }
                    if (successResult != null) {
                        successResult!!.close()
                    }
                    if (errorResult != null) {
                        errorResult!!.close()
                    }
                } catch (e: IOException) {
                    e.printStackTrace()
                }
                if (process != null) {
                    process!!.destroy()
                }
            }
            return CommandResult(result, if (successMsg == null) null else successMsg!!.toString(), if (errorMsg == null) null
                    else errorMsg!!.toString())
        }
    }
}
