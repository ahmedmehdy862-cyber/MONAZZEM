package com.focusstudy.poc

import android.app.Activity
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * The privacy policy in simple formal Arabic (Ahmed's call Dec 6: like every app writes its policy). Shown in full before first use and on the
 * Privacy screen. DRAFT text: it goes to Ahmed for approval before release. Bump [VERSION] whenever
 * the meaning changes so everyone is asked again.
 */
internal object PrivacyPolicyText {
    const val VERSION = 4

    val intro = "يحافظ مُنظِّم على بياناتك في جهازك. توضح هذه الصفحة بصراحة ما يبقى على جهازك، وما يخرج منه وإلى من، وما تستطيع التحكم فيه."

    val sections: List<Pair<String, List<String>>> = listOf(
        "ما يبقى على جهازك" to listOf(
            "تُخزَّن مهامك وعاداتك وورد القرآن وأذكارك وصحتك ومصاريفك ومزاجك وملاحظاتك على جهازك.",
            "تُحسب مواقيت الصلاة على الجهاز. إن سمحت بالموقع التقريبي فيُستخدم لهذا الغرض فقط ولا يُرسل إلى أي جهة.",
            "تعمل التذكيرات والأذان والإشعارات كلها من الجهاز نفسه دون إنترنت.",
            "يُحفظ سجل الصلاة (حالة كل صلاة وعلامة الجماعة) على جهازك. ولا يُرسل مع المزامنة إلا إن فعّلت ذلك بنفسك."
        ),
        "المزامنة (اختيارية)" to listOf(
            "إن فعّلت المزامنة، تُرسل نسخة مشفّرة من بياناتك، ومعها الملاحظات، إلى خادم مُنظِّم لتجدها على جهازك الآخر.",
            "يتم التشفير على جهازك بكلمة مرور المزامنة الخاصة بك. يرى الخادم بيانات مشفّرة فقط ولا يستطيع قراءتها، ولا تُحفظ كلمة المرور على الخادم.",
            "إن نسيت كلمة المرور ومعك كود الاسترجاع فقط، تستطيع استعادة بياناتك. وإن لم يكن معك أيٌّ منهما، فلا أحد يستطيع استعادتها، ولا نحن.",
            PrayerLogSyncText.POLICY_LINE,
            "تستطيع حذف نسخة المزامنة أو الحساب كله من الخادم في أي وقت من شاشة الخصوصية."
        ),
        "قائمة المستخدمين" to listOf(
            "بعد موافقتك، وبعد كل تحديث للتطبيق، يرسل التطبيق تلقائيًا معرّف تثبيت مجهولًا واسمك الذي كتبته في ملفك الشخصي وملفك (طالب أو غيره) ورقم إصدار التطبيق، ويحفظها الخادم في قائمة خاصة بالفريق ليعرف من حدّث ومن لم يحدّث.",
            "إن كان سجلك موجودًا فيُحدَّث الإصدار فقط، ولا يُنشأ سجل مكرر. لا يُرسل بريد إلكتروني ولا رقم هاتف، ولا يرى أي مستخدم آخر اسمك.",
            "يُحذف سجلك من هذه القائمة عند حذف حسابك من شاشة «الخصوصية وبياناتي»."
        ),
        "رسائل الفريق والدعم" to listOf(
            "إن راسلتنا، يُرسل نص رسالتك ومعه اسمك ورقم الإصدار. لا يُرسل بريد إلكتروني ولا رقم هاتف.",
            "تبقى رسائل الدعم إلى أن تحذف حسابك."
        ),
        "المساعد الذكي (اختياري)" to listOf(
            "يعمل المساعد كله على جهازك دون إنترنت.",
            "إن أضفت مفتاحك الشخصي لخدمة خارجية (مثل Gemini أو OpenAI)، فالرسائل التي لا يفهمها المساعد المحلي تُرسل إلى تلك الخدمة وتخضع لسياستها. يُخزَّن المفتاح على جهازك فقط. وبدون مفتاح لا يُرسل شيء."
        ),
        "التحديثات والمحتوى الإضافي" to listOf(
            "يسأل التطبيق خادمنا عن إصدار جديد، ويرسل رقم إصدارك الحالي فقط.",
            "يجلب التطبيق من وقت لآخر محتوى عامًا، مثل «ما الجديد» وقوائم التلاوات والإذاعات والثيمات وعبارات المساعد. لا يحمل هذا الطلب أي بيانات عنك.",
            "لا يبدأ تنزيل التلاوات أو الثيمات إلا بضغطتك، وتستطيع حذفها في أي وقت."
        ),
        "سجل الأخطاء" to listOf(
            "إن حدث عطل، يُسجَّل على جهازك فقط وقت العطل وإصدار التطبيق وطراز الهاتف وموضع الخطأ في الكود، دون مهامك أو ملاحظاتك أو أسمائك أو مواقعك. لا يُرسل تلقائيًا، وأنت من يقرر إرساله أو حذفه."
        ),
        "ما لا نفعله" to listOf(
            "لا نبيع بياناتك ولا نشاركها مع أحد، ولا توجد إعلانات ولا تتبّع.",
            "لا ننقل بياناتك إلى أي طرف آخر ما لم تفعّل الميزة بنفسك."
        ),
        "حقوقك" to listOf(
            "تستطيع حذف نسخة المزامنة والحساب من الخادم، وحذف كل بيانات التطبيق من جهازك، من شاشة «الخصوصية وبياناتي».",
            "إن تغيّرت السياسة بشكل يهمك، فسنطلب موافقتك من جديد."
        )
    )
}

internal object PrivacyConsent {
    private const val PREFS = "privacy_consent"
    private const val KEY = "accepted_version"

    fun isAccepted(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY, 0) >= PrivacyPolicyText.VERSION

    fun accept(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY, PrivacyPolicyText.VERSION).apply()
    }
}

/** Full-screen gate shown before anything else until the person accepts; declining closes the app. */
@Composable
internal fun PrivacyConsentScreen(onAccept: () -> Unit) {
    val context = LocalContext.current
    var agreed by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text("قبل أن نبدأ", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = FocusColors.TextPrimary)
            Spacer(Modifier.height(8.dp))
            Text(PrivacyPolicyText.intro, style = MaterialTheme.typography.bodyMedium, color = FocusColors.TextSecondary)
            PrivacyPolicyText.sections.forEach { (title, lines) ->
                Spacer(Modifier.height(14.dp))
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = FocusColors.TextPrimary)
                lines.forEach { line ->
                    Spacer(Modifier.height(4.dp))
                    Text("• $line", style = MaterialTheme.typography.bodyMedium, color = FocusColors.TextSecondary)
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = agreed, onCheckedChange = { agreed = it })
            Text("قرأت سياسة الخصوصية وأوافق عليها", style = MaterialTheme.typography.bodyMedium, color = FocusColors.TextPrimary)
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { (context as? Activity)?.finish() }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
                Text("لا أوافق")
            }
            Button(onClick = onAccept, enabled = agreed, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
                Text("أوافق وأبدأ")
            }
        }
    }
}
