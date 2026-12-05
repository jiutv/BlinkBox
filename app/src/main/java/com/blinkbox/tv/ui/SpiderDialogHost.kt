package com.blinkbox.tv.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import android.graphics.Bitmap
import coil.compose.AsyncImage
import com.blinkbox.tv.spider.SpiderClient
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.json.JSONArray
import org.json.JSONObject

/**
 * 把 :spider 进程里的 JAR `spider.dialog(...)` 请求渲染到主进程 UI。
 *
 * 支持 title/message、text/textarea/number/password/phone/select/multiselect
 * 输入框、1~3 个按钮、必填/长度校验，以及 JAR 回调返回的
 * message/values/errors/inputs/buttons/close 补丁。
 */
object SpiderDialogHost : SpiderClient.DialogListener {

    data class Field(
        val name: String,
        val label: String,
        val type: String,
        val required: Boolean,
        val min: Int,
        val max: Int,
        val options: List<Pair<String, String>>,
        val enabled: Boolean,
        val initial: String,
    )

    data class Button(
        val id: String,
        val label: String,
        val close: Boolean,
        val enabled: Boolean,
        val fields: List<String>,
        val cancel: Boolean = false,
    )

    data class Request(
        val id: String,
        val title: String,
        val message: String,
        val fields: List<Field>,
        val buttons: List<Button>,
        val hasCallback: Boolean,
        val cancelable: Boolean,
    )

    var request by mutableStateOf<Request?>(null)
        private set
    var message by mutableStateOf("")
        private set
    var values by mutableStateOf<Map<String, String>>(emptyMap())
        private set
    var errors by mutableStateOf<Map<String, String>>(emptyMap())
        private set
    var enabledFields by mutableStateOf<Map<String, Boolean>>(emptyMap())
        private set
    var enabledButtons by mutableStateOf<Map<String, Boolean>>(emptyMap())
        private set
    var busy by mutableStateOf(false)
        private set

    private var sendEvent: ((String) -> Unit)? = null
    private var finish: ((String?) -> Unit)? = null
    private var pendingButton: Button? = null
    private var completed = false

    override fun show(
        dialogId: String,
        options: String,
        hasCallback: Boolean,
        sendEvent: (String) -> Unit,
        finish: (String?) -> Unit,
    ): SpiderClient.DialogSession {
        val parsed = parse(dialogId, options, hasCallback)
        request = parsed
        message = parsed.message
        values = parsed.fields.associate { it.name to it.initial }
        errors = emptyMap()
        enabledFields = parsed.fields.associate { it.name to it.enabled }
        enabledButtons = parsed.buttons.associate { it.id to it.enabled }
        busy = false
        pendingButton = null
        completed = false
        this.sendEvent = sendEvent
        this.finish = finish
        return object : SpiderClient.DialogSession {
            override fun update(patch: String?, error: String?) = applyPatch(patch, error)
            override fun close() = complete(null)
        }
    }

    fun setValue(name: String, value: String) {
        values = values + (name to value)
        if (errors.containsKey(name)) errors = errors - name
    }

    fun submit(buttonId: String) {
        val current = request ?: return
        if (busy || completed) return
        val button = current.buttons.firstOrNull { it.id == buttonId } ?: return
        if (enabledButtons[button.id] == false) return
        if (button.cancel) {
            complete(null)
            return
        }
        val found = validate(current, button)
        if (found.isNotEmpty()) {
            errors = found
            return
        }
        val event = buildEvent(button.id)
        pendingButton = button
        if (!current.hasCallback) {
            complete(event)
            return
        }
        busy = true
        sendEvent?.invoke(event)
    }

    fun dismiss() {
        val current = request ?: return
        if (!current.cancelable || busy) return
        complete(null)
    }

    private fun applyPatch(patch: String?, error: String?) {
        if (completed) return
        if (error != null) {
            complete(null)
            return
        }
        val json = runCatching { JSONObject(patch ?: "{}") }.getOrNull() ?: JSONObject()
        if (json.has("message")) message = json.optString("message")
        json.optJSONObject("values")?.let { updated ->
            val next = HashMap(values)
            for (key in updated.keys()) next[key] = updated.optString(key)
            values = next
        }
        json.optJSONObject("errors")?.let { updated ->
            val next = HashMap(errors)
            for (key in updated.keys()) {
                val text = if (updated.isNull(key)) "" else updated.optString(key)
                if (text.isBlank()) next.remove(key) else next[key] = text
            }
            errors = next
        }
        json.optJSONArray("inputs")?.let { array ->
            val next = HashMap(enabledFields)
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val name = item.optString("name")
                if (name.isNotBlank()) next[name] = item.optBoolean("enabled", true)
            }
            enabledFields = next
        }
        json.optJSONArray("buttons")?.let { array ->
            val next = HashMap(enabledButtons)
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val id = item.optString("id")
                if (id.isNotBlank()) next[id] = item.optBoolean("enabled", true)
            }
            enabledButtons = next
        }
        val button = pendingButton
        if (json.optBoolean("close", button?.close ?: true)) {
            complete(button?.let { buildEvent(it.id) })
        } else {
            busy = false
        }
    }

    private fun complete(result: String?) {
        if (completed) return
        completed = true
        request = null
        message = ""
        values = emptyMap()
        errors = emptyMap()
        enabledFields = emptyMap()
        enabledButtons = emptyMap()
        busy = false
        pendingButton = null
        val callback = finish
        finish = null
        sendEvent = null
        callback?.invoke(result)
    }

    private fun validate(current: Request, button: Button): Map<String, String> {
        val names = button.fields.ifEmpty { current.fields.map { it.name } }.toSet()
        val found = LinkedHashMap<String, String>()
        for (field in current.fields) {
            if (field.name !in names || enabledFields[field.name] == false) continue
            val value = values[field.name].orEmpty().trim()
            val count = if (field.type == "multiselect") {
                value.split(',').count { it.isNotBlank() }
            } else {
                value.length
            }
            when {
                field.required && count == 0 -> found[field.name] = "必填"
                count > 0 && count < field.min -> found[field.name] = "至少 ${field.min} 项"
                count > field.max -> found[field.name] = "最多 ${field.max} 项"
            }
        }
        return found
    }

    private fun buildEvent(buttonId: String): String {
        val current = request
        val payload = JSONObject()
        for (field in current?.fields.orEmpty()) {
            val raw = values[field.name].orEmpty()
            if (field.type == "multiselect") {
                val array = JSONArray()
                raw.split(',').map { it.trim() }.filter { it.isNotBlank() }.forEach(array::put)
                payload.put(field.name, array)
            } else {
                payload.put(field.name, raw)
            }
        }
        return JSONObject()
            .put("button", buttonId)
            .put("values", payload)
            .toString()
    }

    private fun parse(dialogId: String, options: String, hasCallback: Boolean): Request {
        val json = runCatching { JSONObject(options) }.getOrNull() ?: JSONObject()
        val fields = ArrayList<Field>()
        json.optJSONArray("inputs")?.let { array ->
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val name = item.optString("name")
                if (name.isBlank()) continue
                val type = item.optString("type", "text")
                val multiple = type == "multiselect"
                val choices = ArrayList<Pair<String, String>>()
                item.optJSONArray("options")?.let { optionsArray ->
                    for (i in 0 until optionsArray.length()) {
                        when (val raw = optionsArray.opt(i)) {
                            is JSONObject -> {
                                val value = raw.optString("value").ifBlank { raw.optString("name") }
                                if (value.isBlank()) continue
                                val label = raw.optString("label").ifBlank {
                                    raw.optString("name").ifBlank { value }
                                }
                                choices += value to label
                            }
                            null, JSONObject.NULL -> Unit
                            else -> {
                                val text = raw.toString()
                                val value = text.substringBefore("|").trim()
                                if (value.isBlank()) continue
                                val label = text.substringAfter("|", text).trim()
                                choices += value to label
                            }
                        }
                    }
                }
                val initial = when (val raw = item.opt("value")) {
                    is JSONArray -> (0 until raw.length()).joinToString(",") { raw.optString(it) }
                    null, JSONObject.NULL -> ""
                    else -> raw.toString()
                }
                fields += Field(
                    name = name,
                    label = item.optString("label", name),
                    type = type,
                    required = item.optBoolean("required", false),
                    min = item.optInt(if (multiple) "minItems" else "minLength", 0),
                    max = item.optInt(
                        if (multiple) "maxItems" else "maxLength",
                        Int.MAX_VALUE,
                    ),
                    options = choices,
                    enabled = item.optBoolean("enabled", true),
                    initial = initial,
                )
            }
        }
        val buttons = ArrayList<Button>()
        val array = json.optJSONArray("buttons")
        if (array == null) {
            buttons += Button("ok", "确定", true, true, fields.map { it.name })
            buttons += Button("cancel", "取消", true, true, emptyList(), cancel = true)
        } else {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val id = item.optString("id")
                if (id.isBlank()) continue
                val fieldsForButton = ArrayList<String>()
                item.optJSONArray("validate")?.let { validate ->
                    for (i in 0 until validate.length()) fieldsForButton += validate.optString(i)
                }
                buttons += Button(
                    id = id,
                    label = item.optString("label", id),
                    close = item.optBoolean("close", true),
                    enabled = item.optBoolean("enabled", true),
                    fields = fieldsForButton.ifEmpty { fields.map { it.name } },
                )
            }
        }
        return Request(
            id = dialogId,
            title = json.optString("title"),
            message = json.optString("message"),
            fields = fields,
            buttons = buttons,
            hasCallback = hasCallback,
            cancelable = json.optBoolean("cancelable", true),
        )
    }
}

@Composable
fun SpiderDialogLayer() {
    val current = SpiderDialogHost.request ?: return
    AlertDialog(
        onDismissRequest = { SpiderDialogHost.dismiss() },
        title = if (current.title.isBlank()) null else {
            { Text(current.title) }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (SpiderDialogHost.message.isNotBlank()) {
                    Text(SpiderDialogHost.message)
                }
                current.fields.forEach { field ->
                    val enabled = SpiderDialogHost.enabledFields[field.name] != false &&
                        !SpiderDialogHost.busy
                    DialogField(field, enabled)
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.End) {
                current.buttons.forEach { button ->
                    val enabled = SpiderDialogHost.enabledButtons[button.id] != false &&
                        !SpiderDialogHost.busy
                    TextButton(
                        onClick = { SpiderDialogHost.submit(button.id) },
                        enabled = enabled,
                    ) {
                        Text(button.label)
                    }
                }
            }
        },
    )
}

@Composable
private fun DialogField(field: SpiderDialogHost.Field, enabled: Boolean) {
    val value = SpiderDialogHost.values[field.name].orEmpty()
    when (field.type.lowercase()) {
        "qrcode", "qr" -> QrCodeImage(value)
        "image" -> RemoteImage(value)
        "select" -> SelectField(field, value, enabled)
        "multiselect" -> MultiSelectField(field, value, enabled)
        else -> {
            val error = SpiderDialogHost.errors[field.name]
            OutlinedTextField(
                value = value,
                onValueChange = { SpiderDialogHost.setValue(field.name, it) },
                label = { Text(field.label) },
                enabled = enabled,
                singleLine = field.type != "textarea",
                isError = error != null,
                supportingText = if (error == null) null else ({ Text(error) }),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectField(field: SpiderDialogHost.Field, value: String, enabled: Boolean) {
    var expanded by remember { mutableStateOf(false) }
    val label = field.options.firstOrNull { it.first == value }?.second ?: value
    val error = SpiderDialogHost.errors[field.name]
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { if (enabled) expanded = !expanded },
    ) {
        OutlinedTextField(
            value = label,
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            label = { Text(field.label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            isError = error != null,
            supportingText = if (error == null) null else ({ Text(error) }),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .menuAnchor(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            field.options.forEach { (optionValue, optionLabel) ->
                DropdownMenuItem(
                    text = { Text(optionLabel) },
                    onClick = {
                        SpiderDialogHost.setValue(field.name, optionValue)
                        expanded = false
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MultiSelectField(field: SpiderDialogHost.Field, value: String, enabled: Boolean) {
    val selected = remember(value) {
        value.split(',').map { it.trim() }.filter { it.isNotBlank() }.toSet()
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    ) {
        Text(field.label, style = MaterialTheme.typography.bodyMedium)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            field.options.forEach { (optionValue, optionLabel) ->
                val checked = optionValue in selected
                FilterChip(
                    selected = checked,
                    onClick = {
                        val next = if (checked) selected - optionValue else selected + optionValue
                        SpiderDialogHost.setValue(field.name, next.joinToString(","))
                    },
                    label = { Text(optionLabel) },
                    enabled = enabled,
                )
            }
        }
        SpiderDialogHost.errors[field.name]?.let { error ->
            Text(
                error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun QrCodeImage(content: String) {
    if (content.isBlank()) return
    val bitmap = remember(content) {
        runCatching {
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 512, 512)
            val width = matrix.width
            val height = matrix.height
            val pixels = IntArray(width * height)
            for (y in 0 until height) {
                for (x in 0 until width) {
                    pixels[y * width + x] =
                        if (matrix.get(x, y)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
                }
            }
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, width, 0, 0, width, height)
            }
        }.getOrNull()
    } ?: return
    Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = "二维码",
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxWidth()
            .height(220.dp)
            .padding(vertical = 8.dp),
    )
}

@Composable
private fun RemoteImage(url: String) {
    if (url.isBlank()) return
    AsyncImage(
        model = url,
        contentDescription = "图片",
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxWidth()
            .height(220.dp)
            .padding(vertical = 8.dp),
    )
}
