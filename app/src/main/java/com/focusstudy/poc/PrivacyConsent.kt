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
 * The privacy policy in plain, human-written Arabic. Shown in full before first use and on the
 * Privacy screen. DRAFT text: it goes to Ahmed for approval before release. Bump [VERSION] whenever
 * the meaning changes so everyone is asked again.
 */
internal object PrivacyPolicyText {
    const val VERSION = 1

    val intro = "منظم تطبيق بيحافظ على بياناتك عندك. الصفحة دي بتقول لك بصراحة إيه اللي بيبقى على جهازك، وإيه اللي بيخرج منه ولمين، وإيه اللي بتقدر تتحكم فيه."

    val sections: List<Pair<String, List<String>>> = listOf(
        "إيه اللي بيفضل على جهازك" to listOf(
            "مهامك وعاداتك ووردك وأذكارك وصحتك ومصاريفك ومزاجك وملاحظاتك بتتخزن على جهازك.",
            "مواعيد الصلاة بتتحسب على الجهاز. لو سمحت بالموقع التقريبي بيتستخدم لده فقط ومابيتبعتش لأي حد.",
            "التذكيرات والأذان والإشعارات كلها بتشتغل من الجهاز نفسه بدون إنترنت."
        ),
        "المزامنة (اختيارية)" to listOf(
            "لو فعّلت المزامنة، بيتبعت نسخة مشفرة من بياناتك، ومعاها الملاحظات، لخادم منظم عشان تلاقيها على جهازك التاني.",
            "التشفير بيتم على جهازك بكلمة مرور المزامنة بتاعتك. الخادم بيشوف بيانات مشفرة بس ومايقدرش يقراها، وكلمة المرور مابتتحفظش على الخادم.",
            "لو نسيت كلمة المرور ومعاك كود الاسترجاع بس، تقدر ترجع. لو مفيش ولا واحد منهم، مفيش حد يقدر يرجّع بياناتك، حتى إحنا.",
            "تقدر تمسح نسخة المزامنة أو الحساب كله من الخادم في أي وقت من شاشة الخصوصية."
        ),
        "رسائل الفريق والدعم" to listOf(
            "لو استخدمت رسائل الفريق أو راسلتنا، بيتبعت معرّف تثبيت مجهول واسمك وملفك (طالب أو غيره) وإصدار التطبيق ونص رسالتك. مفيش بريد إلكتروني ولا رقم تليفون.",
            "رسائل الدعم بتفضل لحد ما تمسح حسابك."
        ),
        "المساعد الذكي (اختياري)" to listOf(
            "المساعد بيشتغل كله على جهازك بدون إنترنت.",
            "لو أضفت مفتاحك الشخصي لخدمة خارجية (زي Gemini أو OpenAI)، الرسائل اللي المساعد المحلي مش فاهمها بتتبعت لتلك الخدمة وبتخضع لسياستها. المفتاح بيتخزن على جهازك فقط. ومن غير مفتاح مفيش حاجة بتتبعت."
        ),
        "التحديثات وسجل الأخطاء" to listOf(
            "التطبيق بيسأل خادمنا عن إصدار جديد، وبيبعت رقم إصدارك الحالي فقط.",
            "لو حصل عطل، بيتسجل على جهازك فقط وقت العطل وإصدار التطبيق وطراز الهاتف ومكان الخطأ في الكود، من غير مهامك أو ملاحظاتك أو أسمائك أو مواقعك. مابيتبعتش تلقائيًا، وأنت اللي بتقرر تبعته أو تمسحه."
        ),
        "اللي مابنعملوش" to listOf(
            "مابنبيعش بياناتك ولا بنشاركها مع حد، ومفيش إعلانات ولا تتبع.",
            "ماننقلش بياناتك لأي طرف تاني من غير ما أنت تفعّل الميزة بنفسك."
        ),
        "حقوقك" to listOf(
            "تقدر تمسح نسخة المزامنة والحساب من الخادم، وتمسح كل بيانات التطبيق من جهازك، من شاشة «الخصوصية وبياناتي».",
            "لو السياسة اتغيرت بشكل يهمك، هنطلب موافقتك من جديد."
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
            Text("قبل ما نبدأ", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = FocusColors.TextPrimary)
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
