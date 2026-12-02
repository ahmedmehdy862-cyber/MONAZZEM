package com.focusstudy.poc.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Same promises as the Android privacy text, adapted to what the Windows app really does. */
internal object PrivacyInfo {
    const val INTRO = "منظم بيحافظ على بياناتك عندك. هنا بنقول لك بصراحة إيه اللي بيفضل على جهازك، وإيه اللي بيخرج منه ولمين."

    val sections: List<Pair<String, List<String>>> = listOf(
        "إيه اللي بيفضل على جهازك" to listOf(
            "مهامك وعاداتك ووردك وأذكارك وصحتك ومصاريفك ومزاجك وملاحظاتك بتتخزن على جهازك.",
            "مواعيد الصلاة والتذكيرات والأذان بتشتغل من الجهاز نفسه بدون إنترنت.",
            "المساعد بيشتغل كله على جهازك بدون إنترنت.",
        ),
        "المزامنة (اختيارية)" to listOf(
            "لو فعّلت المزامنة، بيتبعت نسخة مشفرة من بياناتك لخادم منظم عشان تلاقيها على جهازك التاني.",
            "التشفير بيتم على جهازك بكلمة مرور المزامنة بتاعتك. الخادم بيشوف بيانات مشفرة بس ومايقدرش يقراها.",
            "لو نسيت كلمة المرور ومعاك كود الاسترجاع بس، تقدر ترجع. لو مفيش ولا واحد منهم، مفيش حد يقدر يرجّع بياناتك، حتى إحنا.",
        ),
        "التحديثات وسجل الأخطاء" to listOf(
            "زر «ابحث عن تحديث» بيسأل خادمنا عن إصدار جديد وبيبعت رقم إصدارك الحالي فقط. مابيثبّتش حاجة لوحده.",
            "لو حصل عطل، بيتسجل على جهازك فقط وقت العطل وإصدار التطبيق ومكان الخطأ في الكود، من غير مهامك أو ملاحظاتك. مابيتبعتش تلقائيًا.",
        ),
        "اللي مابنعملوش" to listOf(
            "مابنبيعش بياناتك ولا بنشاركها مع حد، ومفيش إعلانات ولا تتبع.",
        ),
    )
}

@Composable
internal fun PrivacyInfoCard() {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("الخصوصية وبياناتي", fontWeight = FontWeight.Bold)
            Text(PrivacyInfo.INTRO, fontSize = 12.sp)
            for ((title, lines) in PrivacyInfo.sections) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                for (line in lines) Text("• $line", fontSize = 12.sp)
            }
        }
    }
}
