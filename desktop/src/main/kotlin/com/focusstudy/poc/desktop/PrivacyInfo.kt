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
    const val INTRO = "يحافظ مُنظِّم على بياناتك في جهازك. نوضح هنا بصراحة ما يبقى على جهازك، وما يخرج منه وإلى من."

    val sections: List<Pair<String, List<String>>> = listOf(
        "ما يبقى على جهازك" to listOf(
            "تُخزَّن مهامك وعاداتك وورد القرآن وأذكارك وصحتك ومصاريفك ومزاجك وملاحظاتك على جهازك.",
            "تعمل مواقيت الصلاة والتذكيرات والأذان من الجهاز نفسه دون إنترنت.",
            "يعمل المساعد كله على جهازك دون إنترنت.",
            "يُحفظ سجل الصلاة (حالة كل صلاة وعلامة الجماعة) على جهازك. ولا يُرسل مع المزامنة إلا إن فعّلت ذلك بنفسك.",
        ),
        "المزامنة (اختيارية)" to listOf(
            "إن فعّلت المزامنة، تُرسل نسخة مشفّرة من بياناتك إلى خادم مُنظِّم لتجدها على جهازك الآخر.",
            "يتم التشفير على جهازك بكلمة مرور المزامنة الخاصة بك. يرى الخادم بيانات مشفّرة فقط ولا يستطيع قراءتها.",
            "إن نسيت كلمة المرور ومعك كود الاسترجاع فقط، تستطيع استعادة بياناتك. وإن لم يكن معك أيٌّ منهما، فلا أحد يستطيع استعادتها، ولا نحن.",
            "سجل الصلاة لا يُرسل أبدًا إلا إن فعّلت ذلك بنفسك من شاشة المزامنة، وعندها يُرسل مشفّرًا ولا يقرؤه الخادم.",
        ),
        "التحديثات والمحتوى الإضافي" to listOf(
            "يسأل زر «ابحث عن تحديث» خادمنا عن إصدار جديد، ويرسل رقم إصدارك الحالي فقط. ولا يثبّت شيئًا من تلقاء نفسه.",
            "ويسأل التطبيق الخادم نفسه في الخلفية كل ست ساعات تقريبًا بالطريقة نفسها، فإن وجد إصدارًا جديدًا أظهر لك إشعارًا واحدًا لكل إصدار. لا ينزّل ولا يثبّت شيئًا إلا بضغطتك.",
            "يجلب التطبيق من وقت لآخر محتوى عامًا، مثل «ما الجديد» وقوائم التلاوات والإذاعات والثيمات. لا يحمل هذا الطلب أي بيانات عنك.",
            "لا يبدأ تنزيل التلاوات أو الثيمات إلا بضغطتك.",
        ),
        "قائمة المستخدمين" to listOf(
            "بعد موافقتك، وبعد كل تحديث للتطبيق، يرسل التطبيق تلقائيًا معرّف تثبيت مجهولًا واسمك الذي كتبته ورقم إصدار التطبيق، ويحفظها الخادم في قائمة خاصة بالفريق ليعرف من حدّث ومن لم يحدّث.",
            "إن كان سجلك موجودًا فيُحدَّث الإصدار فقط، ولا يُنشأ سجل مكرر. لا يُرسل بريد إلكتروني ولا رقم هاتف، ولا يرى أي مستخدم آخر اسمك.",
            "تستطيع تغيير الاسم أو حذف سجلك في أي وقت من الإعدادات.",
        ),
        "سجل الأخطاء" to listOf(
            "إن حدث عطل، يُسجَّل على جهازك فقط وقت العطل وإصدار التطبيق وموضع الخطأ في الكود، دون مهامك أو ملاحظاتك. لا يُرسل تلقائيًا.",
        ),
        "ما لا نفعله" to listOf(
            "لا نبيع بياناتك ولا نشاركها مع أحد، ولا توجد إعلانات ولا تتبّع.",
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
