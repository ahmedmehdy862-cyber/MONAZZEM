package com.focusstudy.poc.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * جولة ويندوز التعريفية: بطاقة فوق المحتوى تفتح كل شاشة وتشرح ما تضغطه وفائدته.
 * لا بقعة ضوء هنا (النافذة قابلة لتغيير الحجم)، وهذا فرق معلن عن أندرويد.
 * تُعرض مرة واحدة، وتُعاد من «الإعدادات».
 */
data class DesktopTourStep(val title: String, val body: String, val screen: Screen)

object DesktopTour {
    const val SEEN_KEY = "tour_seen_v1"

    val steps: List<DesktopTourStep> = listOf(
        DesktopTourStep(
            "أهلًا بك في مُنظِّم",
            "جولة قصيرة تعرّفك على كل ما في التطبيق: ماذا تضغط ولماذا. تقدر تتخطاها في أي وقت، وتعيدها من «الإعدادات».",
            Screen.Today,
        ),
        DesktopTourStep(
            "صوت منظم",
            "في «الإعدادات» تختار لرفيقك صوت ولد أو بنت، أو توقفه. يحييك كل صباح باسمك ويشجعك عند الإنجاز، بصوت ويندوز المدمج بلا تسجيلات ولا اتصال، ولا يتكلم أثناء التركيز.",
            Screen.Today,
        ),
        DesktopTourStep(
            "القائمة الجانبية",
            "اضغط السهم ‹ على الحافة اليمنى لفتح كل الأقسام، وأعد طيّه ليتسع المحتوى. يُحفظ اختيارك بين المرات.",
            Screen.Today,
        ),
        DesktopTourStep(
            "يومي",
            "هذه نقطة البداية: مهام يومك وهدف التركيز. اضغط «نافذة مصغرة» في الشريط العلوي لنافذة صغيرة تبقى فوق النوافذ.",
            Screen.Today,
        ),
        DesktopTourStep(
            "مهامي",
            "هنا كل مهامك. أضف مهمة، واضغط عليها لإنجازها أو تعديلها، فلا يضيع شيء مما عليك.",
            Screen.Tasks,
        ),
        DesktopTourStep(
            "التقويم",
            "ترى مواعيد الشهر وتضيف حدثًا مع تذكير، فيصلك التنبيه في موعده.",
            Screen.Calendar,
        ),
        DesktopTourStep(
            "موادي",
            "تابع موادك الدراسية واربط مهامك بكل مادة لتعرف أين تحتاج مزيدًا من الجهد.",
            Screen.Subjects,
        ),
        DesktopTourStep(
            "المساعد",
            "اسأل «منظم» عن وردك ومهامك ويومك ليجيبك فورًا. كل ما يعرفه عنك محفوظ على جهازك فقط.",
            Screen.Assistant,
        ),
        DesktopTourStep(
            "مواقيت الصلاة",
            "حدد موقعك مرة واحدة لتظهر مواقيت صلاة اليوم، ثم يصلك الأذان في وقته.",
            Screen.Prayer,
        ),
        DesktopTourStep(
            "صحتي وعاداتي",
            "سجّل صحة يومك وعاداتك ووردك لتبني سلسلة التزام تفخر بها.",
            Screen.Habits,
        ),
        DesktopTourStep(
            "المصحف والاستماع",
            "اقرأ المصحف صفحة بصفحة بخط واضح، ومن «استماع للقرآن» تسمع التلاوة وأنت تتابع.",
            Screen.Quran,
        ),
        DesktopTourStep(
            "الأذكار والمسبحة",
            "اختر ذكرًا وعُدّ بضغطة على الحلقة، فتمتلئ نقطة نقطة مع صوت نقرة خفيف. وعند «سبحان الله» مئة مرة يظهر الحديث في فضلها.",
            Screen.Adhkar,
        ),
        DesktopTourStep(
            "سجل الصلاة",
            "سجّل صلواتك يومًا بيوم وشاهد التزامك. يبقى السجل على جهازك، ولا يُرسل إلى أي خادم إلا إذا فعّلت المزامنة بنفسك.",
            Screen.PrayerLog,
        ),
        DesktopTourStep(
            "كورساتي ومهاراتي وأهدافي",
            "تابع كورساتك ومهاراتك وأهدافك في أقسام منفصلة، ودوّن أفكارك في «ملاحظاتي».",
            Screen.Courses,
        ),
        DesktopTourStep(
            "جلسات التركيز",
            "ابدأ جلسة تركيز واترك النافذة المصغرة فوق نوافذك لتتابع الوقت وأنت تعمل. الويدجتس خاصة بأندرويد، وهذه النافذة هي البديل في ويندوز.",
            Screen.Focus,
        ),
        DesktopTourStep(
            "الإعدادات",
            "اختر الثيم الذي يريحك، أو نزّل ثيمًا جديدًا من «متجر الثيمات»، واضبط اسمك والمزامنة الاختيارية والخصوصية، وأعد هذه الجولة متى شئت.",
            Screen.Settings,
        ),
    )
}

@Composable
fun DesktopTourCard(state: DesktopAppState) {
    DesktopTourCardContent(
        index = state.tourStep,
        onNext = { state.tourNext() },
        onBack = { state.tourBack() },
        onSkip = { state.finishTour() },
    )
}

@Composable
internal fun DesktopTourCardContent(index: Int, onNext: () -> Unit, onBack: () -> Unit, onSkip: () -> Unit) {
    val steps = DesktopTour.steps
    if (index < 0 || index > steps.lastIndex) return
    val step = steps[index]
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("الخطوة ${toArabicIndic(index + 1)} من ${toArabicIndic(steps.size)}", fontSize = 12.sp)
            Text(step.title, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(step.body, fontSize = 14.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onNext) {
                    Text(if (index == steps.lastIndex) "ابدأ الآن" else "التالي")
                }
                if (index > 0) {
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = onBack) { Text("السابق") }
                }
                Spacer(Modifier.weight(1f))
                if (index < steps.lastIndex) {
                    TextButton(onClick = onSkip) { Text("تخطّي الجولة") }
                }
            }
        }
    }
}
