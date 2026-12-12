package com.github.tvbox.osc.ui.dialog

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Toast
import com.chad.library.adapter.base.BaseQuickAdapter
import com.github.tvbox.osc.R
import com.github.tvbox.osc.base.App
import com.github.tvbox.osc.data.AppDataManager
import com.github.tvbox.osc.ui.adapter.BackupAdapter
import com.github.tvbox.osc.util.FileUtils
import com.hjq.permissions.OnPermissionCallback
import com.hjq.permissions.Permission
import com.hjq.permissions.XXPermissions
import com.owen.tvrecyclerview.widget.TvRecyclerView
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date

class BackupDialog(context: Context) : BaseDialog(context) {

    init {
        setContentView(R.layout.dialog_backup)
        val tvRecyclerView = findViewById<TvRecyclerView>(R.id.list)
        val backupAdapter = BackupAdapter()
        tvRecyclerView.adapter = backupAdapter
        backupAdapter.setNewData(allBackup())
        backupAdapter.setOnItemChildClickListener(object : BaseQuickAdapter.OnItemChildClickListener {
            override fun onItemChildClick(adapter: BaseQuickAdapter<*, *>, view: View, position: Int) {
                if (view.id == R.id.tvName) {
                    restore(adapter.getItem(position) as String)
                } else if (view.id == R.id.tvDel) {
                    delete(adapter.getItem(position) as String)
                    backupAdapter.setNewData(allBackup())
                }
            }
        })
        findViewById<View>(R.id.backupNow).setOnClickListener {
            backup()
            backupAdapter.setNewData(allBackup())
        }
        findViewById<View>(R.id.storagePermission).setOnClickListener {
            if (XXPermissions.isGranted(getContext(), Permission.Group.STORAGE)) {
                Toast.makeText(getContext(), "已获得存储权限", Toast.LENGTH_SHORT).show()
            } else {
                XXPermissions.with(getContext())
                    .permission(Permission.Group.STORAGE)
                    .request(object : OnPermissionCallback {
                        override fun onGranted(permissions: MutableList<String>, all: Boolean) {
                            if (all) {
                                backupAdapter.setNewData(allBackup())
                                Toast.makeText(getContext(), "已获得存储权限", Toast.LENGTH_SHORT).show()
                            }
                        }

                        override fun onDenied(permissions: MutableList<String>, never: Boolean) {
                            if (never) {
                                Toast.makeText(getContext(), "获取存储权限失败,请在系统设置中开启", Toast.LENGTH_SHORT)
                                    .show()
                                XXPermissions.startPermissionActivity(
                                    getContext() as Activity,
                                    permissions
                                )
                            } else {
                                Toast.makeText(getContext(), "获取存储权限失败", Toast.LENGTH_SHORT).show()
                            }
                        }
                    })
            }
        }
    }

    private fun allBackup(): List<String> {
        val result = ArrayList<String>()
        try {
            val root = Environment.getExternalStorageDirectory().absolutePath
            val file = File("$root/tvbox_backup/")
            val list = file.listFiles() ?: emptyArray()
            list.sortWith(Comparator<File> { o1, o2 ->
                if (o1.isDirectory && o2.isFile) -1
                else if (o1.isFile && o2.isDirectory) 1
                else o2.name.compareTo(o1.name)
            })
            if (file.exists()) {
                for (f in list) {
                    if (result.size > 10) {
                        FileUtils.recursiveDelete(f)
                        continue
                    }
                    if (f.isDirectory) {
                        result.add(f.name)
                    }
                }
            }
        } catch (e: Throwable) {
            e.printStackTrace()
        }
        return result
    }

    private fun restore(dir: String) {
        try {
            val root = Environment.getExternalStorageDirectory().absolutePath
            val backup = File("$root/tvbox_backup/$dir")
            if (backup.exists()) {
                val db = File(backup, "sqlite")
                if (AppDataManager.restore(db)) {
                    val data = FileUtils.readSimple(File(backup, "hawk"))
                    if (data != null) {
                        val hawkJson = String(data, charset("UTF-8"))
                        val jsonObject = JSONObject(hawkJson)
                        val it = jsonObject.keys()
                        val sharedPreferences = App.getInstance()
                            .getSharedPreferences("Hawk2", Context.MODE_PRIVATE)
                        while (it.hasNext()) {
                            val key = it.next()
                            val value = jsonObject.getString(key)
                            if (key == "cipher_key") {
                                App.getInstance()
                                    .getSharedPreferences("crypto.KEY_256", Context.MODE_PRIVATE)
                                    .edit().putString(key, value).commit()
                            } else {
                                sharedPreferences.edit().putString(key, value).commit()
                            }
                        }
                        Toast.makeText(getContext(), "恢复成功,即将自动重启应用!", Toast.LENGTH_SHORT).show()
                        Handler(Looper.getMainLooper()).postDelayed({ restartApp() }, 3000)
                    } else {
                        Toast.makeText(getContext(), "Hawk恢复失败!", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    Toast.makeText(getContext(), "DB文件恢复失败!", Toast.LENGTH_SHORT).show()
                }
            }
        } catch (e: Throwable) {
            e.printStackTrace()
        }
    }

    private fun restartApp() {
        val context = getContext() ?: return
        val i = context.packageManager.getLaunchIntentForPackage(context.packageName)
        if (i != null) {
            i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            context.startActivity(i)
            System.exit(0)
        }
    }

    private fun backup() {
        try {
            val root = Environment.getExternalStorageDirectory().absolutePath
            val file = File("$root/tvbox_backup/")
            if (!file.exists()) file.mkdirs()
            val now = Date()
            val f = SimpleDateFormat("yyyy-MM-dd-HHmmss")
            val backup = File(file, f.format(now))
            backup.mkdirs()
            val db = File(backup, "sqlite")
            if (AppDataManager.backup(db)) {
                var sharedPreferences = App.getInstance()
                    .getSharedPreferences("Hawk2", Context.MODE_PRIVATE)
                val jsonObject = JSONObject()
                for (key in sharedPreferences.all.keys) {
                    jsonObject.put(key, sharedPreferences.getString(key, ""))
                }
                sharedPreferences = App.getInstance()
                    .getSharedPreferences("crypto.KEY_256", Context.MODE_PRIVATE)
                for (key in sharedPreferences.all.keys) {
                    jsonObject.put(key, sharedPreferences.getString(key, ""))
                }
                if (!FileUtils.writeSimple(
                        jsonObject.toString().toByteArray(charset("UTF-8")),
                        File(backup, "hawk")
                    )
                ) {
                    backup.delete()
                    Toast.makeText(getContext(), "备份Hawk失败!", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(getContext(), "备份成功!", Toast.LENGTH_SHORT).show()
                }
            } else {
                Toast.makeText(getContext(), "DB文件不存在!", Toast.LENGTH_SHORT).show()
                backup.delete()
            }
        } catch (e: Throwable) {
            e.printStackTrace()
            Toast.makeText(getContext(), "备份失败!", Toast.LENGTH_SHORT).show()
        }
    }

    private fun delete(dir: String) {
        try {
            val root = Environment.getExternalStorageDirectory().absolutePath
            val backup = File("$root/tvbox_backup/$dir")
            FileUtils.recursiveDelete(backup)
            Toast.makeText(getContext(), "删除成功!", Toast.LENGTH_SHORT).show()
        } catch (e: Throwable) {
            e.printStackTrace()
        }
    }
}
