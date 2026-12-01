package com.focusstudy.poc

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

/** إعداد المساعد السحابي الاختياري (مفتاح المستخدم نفسه). مغلق افتراضيًا. */
@Composable
internal fun AssistantCloudDialog(
    initial: CloudConfig,
    onSave: (CloudConfig) -> Unit,
    onDismiss: () -> Unit
) {
    var provider by remember { mutableStateOf(initial.provider) }
    var key by remember { mutableStateOf(initial.apiKey) }
    var model by remember { mutableStateOf(initial.model) }
    var baseUrl by remember { mutableStateOf(initial.baseUrl) }
    var enabled by remember { mutableStateOf(initial.enabled) }
    var consent by remember { mutableStateOf(initial.consent) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("مساعد أذكى (اختياري)") },
        text = {
            Column {
                Text(
                    "بدون مفتاح المساعد شغال كامل على جهازك وبدون إنترنت. لو أضفت مفتاحك المجاني (مثلًا من Google AI Studio)، " +
                        "الرسائل اللي المساعد المحلي مش فاهمها هتروح للخدمة دي عشان تفهمها وتنفذ طلباتك. " +
                        "اللي بيتبعت: رسالتك + عناوين المهام المفتوحة وأسماء العادات. الملاحظات والبيانات التانية مش بتتبعت. " +
                        "تنبيه: الخطة المجانية في Gemini ممكن Google تستخدم الكلام المرسل لتحسين منتجاتها.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(
                        selected = provider == CloudConfig.PROVIDER_GEMINI,
                        onClick = { provider = CloudConfig.PROVIDER_GEMINI },
                        label = { Text("Gemini") }
                    )
                    Spacer(Modifier.width(8.dp))
                    FilterChip(
                        selected = provider == CloudConfig.PROVIDER_OPENAI,
                        onClick = { provider = CloudConfig.PROVIDER_OPENAI },
                        label = { Text("متوافق مع OpenAI") }
                    )
                }
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    label = { Text("مفتاح API") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("اسم النموذج (تقدر تغيّره)") },
                    singleLine = true
                )
                if (provider == CloudConfig.PROVIDER_OPENAI) {
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = { Text("العنوان الأساسي (اختياري)") },
                        singleLine = true
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Switch(checked = consent, onCheckedChange = { consent = it })
                    Spacer(Modifier.width(8.dp))
                    Text("أوافق على إرسال الرسائل للخدمة دي", style = MaterialTheme.typography.bodySmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                    Spacer(Modifier.width(8.dp))
                    Text("تفعيل المساعد الأذكى", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(CloudConfig(provider, key.trim(), model.trim(), baseUrl.trim(), enabled, consent))
            }) { Text("حفظ") }
        },
        dismissButton = {
            TextButton(onClick = {
                onSave(CloudConfig(provider, "", model.trim(), baseUrl.trim(), false, false))
            }) { Text("مسح المفتاح وإيقاف") }
        }
    )
}
