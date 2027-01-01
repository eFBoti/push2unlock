package com.example.push2unlock

import android.app.LocaleManager
import android.content.Context
import android.content.res.Resources
import android.os.Build
import java.util.Locale

/** Fixed, offline translations selected from the device's system locale list. */
object UnlockText {
    data class Text(val language: String, val expiredTitle: String, val unlockMessage: String,
                    val monitoringTitle: String, val monitoringMessage: String)

    private val translations = mapOf(
        "en" to Text("en", "Screen time expired", "Open Push2Unlock and complete the exercise to unlock your apps.", "Push2Unlock is monitoring", "Open Push2Unlock to earn exercise time."),
        "hu" to Text("hu", "Lejárt a képernyőidő", "A feloldáshoz nyisd meg a Push2Unlockot, és végezd el a gyakorlatot.", "A Push2Unlock figyelése aktív", "Nyisd meg a Push2Unlockot a képernyőidő megszerzéséhez."),
        "ro" to Text("ro", "Timpul de utilizare a expirat", "Deschide Push2Unlock și efectuează exercițiul pentru a debloca aplicațiile.", "Monitorizarea Push2Unlock este activă", "Deschide Push2Unlock pentru a câștiga timp de utilizare."),
        "de" to Text("de", "Bildschirmzeit abgelaufen", "Öffne Push2Unlock und mache die Übung, um die Apps zu entsperren.", "Push2Unlock überwacht die Apps", "Öffne Push2Unlock, um dir Bildschirmzeit zu verdienen."),
        "sv" to Text("sv", "Skärmtiden är slut", "Öppna Push2Unlock och gör övningen för att låsa upp apparna.", "Push2Unlock övervakar apparna", "Öppna Push2Unlock för att få mer skärmtid."),
        "nb" to Text("nb", "Skjermtiden er ute", "Åpne Push2Unlock og gjør øvelsen for å låse opp appene.", "Push2Unlock overvåker appene", "Åpne Push2Unlock for å få mer skjermtid."),
        "nn" to Text("nn", "Skjermtida er ute", "Opne Push2Unlock og gjer øvinga for å låse opp appane.", "Push2Unlock overvakar appane", "Opne Push2Unlock for å få meir skjermtid."),
        "da" to Text("da", "Skærmtiden er udløbet", "Åbn Push2Unlock, og udfør øvelsen for at låse appsene op.", "Push2Unlock overvåger appsene", "Åbn Push2Unlock for at få mere skærmtid."),
        "fi" to Text("fi", "Ruutuaika on päättynyt", "Avaa Push2Unlock ja tee harjoitus avataksesi sovellukset.", "Push2Unlock valvoo sovelluksia", "Avaa Push2Unlock ansaitaksesi lisää ruutuaikaa."),
        "fr" to Text("fr", "Temps d’écran écoulé", "Ouvre Push2Unlock et fais l’exercice pour débloquer tes applications.", "Surveillance Push2Unlock active", "Ouvre Push2Unlock pour gagner du temps d’écran."),
        "es" to Text("es", "Se acabó el tiempo de pantalla", "Abre Push2Unlock y completa el ejercicio para desbloquear tus aplicaciones.", "Push2Unlock está supervisando", "Abre Push2Unlock para ganar tiempo de pantalla."),
        "it" to Text("it", "Tempo di utilizzo scaduto", "Apri Push2Unlock e completa l’esercizio per sbloccare le app.", "Monitoraggio Push2Unlock attivo", "Apri Push2Unlock per guadagnare tempo di utilizzo."),
        "pt" to Text("pt", "O tempo de ecrã terminou", "Abre o Push2Unlock e completa o exercício para desbloquear as aplicações.", "Monitorização Push2Unlock ativa", "Abre o Push2Unlock para ganhar tempo de ecrã."),
        "pt-BR" to Text("pt-BR", "O tempo de tela acabou", "Abra o Push2Unlock e complete o exercício para desbloquear os aplicativos.", "Monitoramento Push2Unlock ativo", "Abra o Push2Unlock para ganhar mais tempo de tela."),
        "nl" to Text("nl", "Schermtijd is voorbij", "Open Push2Unlock en doe de oefening om je apps te ontgrendelen.", "Push2Unlock houdt de apps in de gaten", "Open Push2Unlock om schermtijd te verdienen."),
        "pl" to Text("pl", "Czas przed ekranem minął", "Otwórz Push2Unlock i wykonaj ćwiczenie, aby odblokować aplikacje.", "Monitorowanie Push2Unlock włączone", "Otwórz Push2Unlock, aby zyskać czas przed ekranem."),
        "cs" to Text("cs", "Čas u obrazovky vypršel", "Otevři Push2Unlock a dokonči cvičení, abys odemkl aplikace.", "Push2Unlock sleduje aplikace", "Otevři Push2Unlock a získej čas u obrazovky."),
        "sk" to Text("sk", "Čas pri obrazovke vypršal", "Otvor Push2Unlock a dokonči cvičenie, aby si odomkol aplikácie.", "Push2Unlock sleduje aplikácie", "Otvor Push2Unlock a získaj čas pri obrazovke."),
        "hr" to Text("hr", "Vrijeme pred zaslonom je isteklo", "Otvori Push2Unlock i dovrši vježbu za otključavanje aplikacija.", "Push2Unlock nadzire aplikacije", "Otvori Push2Unlock za dodatno vrijeme pred zaslonom."),
        "sl" to Text("sl", "Čas pred zaslonom je potekel", "Odpri Push2Unlock in opravi vajo za odklepanje aplikacij.", "Push2Unlock nadzira aplikacije", "Odpri Push2Unlock in pridobi čas pred zaslonom."),
        "sr" to Text("sr", "Vreme pred ekranom je isteklo", "Otvori Push2Unlock i uradi vežbu da otključaš aplikacije.", "Push2Unlock nadgleda aplikacije", "Otvori Push2Unlock da dobiješ više vremena pred ekranom."),
        "sr-Cyrl" to Text("sr-Cyrl", "Време пред екраном је истекло", "Отвори Push2Unlock и уради вежбу да откључаш апликације.", "Push2Unlock надгледа апликације", "Отвори Push2Unlock да добијеш више времена пред екраном."),
        "bg" to Text("bg", "Времето пред екрана изтече", "Отвори Push2Unlock и изпълни упражнението, за да отключиш приложенията.", "Наблюдението от Push2Unlock е активно", "Отвори Push2Unlock, за да спечелиш време пред екрана."),
        "uk" to Text("uk", "Час перед екраном вичерпано", "Відкрий Push2Unlock і виконай вправу, щоб розблокувати застосунки.", "Відстеження Push2Unlock активне", "Відкрий Push2Unlock, щоб отримати час перед екраном."),
        "ru" to Text("ru", "Экранное время истекло", "Открой Push2Unlock и выполни упражнение, чтобы разблокировать приложения.", "Контроль Push2Unlock активен", "Открой Push2Unlock, чтобы получить экранное время."),
        "tr" to Text("tr", "Ekran süresi doldu", "Uygulamaların kilidini açmak için Push2Unlock'u aç ve egzersizi tamamla.", "Push2Unlock izleme etkin", "Ekran süresi kazanmak için Push2Unlock'u aç."),
        "el" to Text("el", "Ο χρόνος οθόνης έληξε", "Άνοιξε το Push2Unlock και ολοκλήρωσε την άσκηση για να ξεκλειδώσεις τις εφαρμογές.", "Η παρακολούθηση Push2Unlock είναι ενεργή", "Άνοιξε το Push2Unlock για να κερδίσεις χρόνο οθόνης."),
        "zh-Hans" to Text("zh-Hans", "屏幕使用时间已结束", "打开 Push2Unlock 并完成运动，即可解锁应用。", "Push2Unlock 正在监控", "打开 Push2Unlock 获取屏幕使用时间。"),
        "zh-Hant" to Text("zh-Hant", "螢幕使用時間已結束", "開啟 Push2Unlock 並完成運動，即可解鎖應用程式。", "Push2Unlock 正在監控", "開啟 Push2Unlock 以獲得螢幕使用時間。"),
        "ja" to Text("ja", "利用時間が終了しました", "Push2Unlockを開いて運動を完了すると、アプリのロックを解除できます。", "Push2Unlockでアプリを監視中", "Push2Unlockを開いて利用時間を獲得してください。"),
        "ko" to Text("ko", "화면 사용 시간이 끝났어요", "Push2Unlock을 열고 운동을 완료하면 앱의 잠금을 해제할 수 있어요.", "Push2Unlock에서 앱 사용을 관리 중입니다", "Push2Unlock을 열고 화면 사용 시간을 얻으세요."),
        "ar" to Text("ar", "انتهى وقت استخدام الشاشة", "افتح Push2Unlock وأكمل التمرين لإلغاء قفل التطبيقات.", "مراقبة Push2Unlock نشطة", "افتح Push2Unlock للحصول على وقت إضافي للشاشة."),
        "he" to Text("he", "זמן המסך הסתיים", "יש לפתוח את Push2Unlock ולהשלים את התרגיל כדי לבטל את נעילת האפליקציות.", "המעקב של Push2Unlock פעיל", "יש לפתוח את Push2Unlock כדי לקבל זמן מסך נוסף."),
        "hi" to Text("hi", "स्क्रीन टाइम पूरा हुआ", "ऐप अनलॉक करने के लिए Push2Unlock खोलें और व्यायाम पूरा करें।", "Push2Unlock निगरानी सक्रिय है", "स्क्रीन टाइम पाने के लिए Push2Unlock खोलें।"),
        "id" to Text("id", "Waktu layar habis", "Buka Push2Unlock dan selesaikan latihan untuk membuka kunci aplikasi.", "Pemantauan Push2Unlock aktif", "Buka Push2Unlock untuk mendapatkan waktu layar."),
        "vi" to Text("vi", "Đã hết thời gian sử dụng màn hình", "Mở Push2Unlock và hoàn thành bài tập để mở khóa ứng dụng.", "Push2Unlock đang giám sát", "Mở Push2Unlock để có thêm thời gian sử dụng màn hình."),
        "th" to Text("th", "หมดเวลาใช้งานหน้าจอแล้ว", "เปิด Push2Unlock และทำแบบฝึกให้เสร็จเพื่อปลดล็อกแอป", "Push2Unlock กำลังตรวจสอบการใช้งาน", "เปิด Push2Unlock เพื่อรับเวลาใช้งานหน้าจอเพิ่ม"),
    )

    private fun keys(locale: Locale): List<String> {
        val lang = locale.language.lowercase(Locale.ROOT)
        return when (lang) {
            "zh" -> listOf(if (locale.script == "Hant" || locale.country in setOf("TW", "HK", "MO")) "zh-Hant" else "zh-Hans")
            "pt" -> if (locale.country == "BR") listOf("pt-BR", "pt") else listOf("pt")
            "sr" -> if (locale.script != "Latn") listOf("sr-Cyrl", "sr") else listOf("sr")
            "no" -> listOf("nb")
            "iw" -> listOf("he")
            "in" -> listOf("id")
            else -> listOf(lang)
        }
    }

    fun forSystem(context: Context): Text {
        val locales = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try { context.getSystemService(LocaleManager::class.java)?.systemLocales }
            catch (_: Exception) { null }
        } else null
        val system = locales ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N)
            Resources.getSystem().configuration.locales else null
        if (system != null) {
            for (i in 0 until system.size()) {
                val locale = system[i] ?: continue
                for (key in keys(locale)) translations[key]?.let { return it }
            }
        } else {
            @Suppress("DEPRECATION")
            val locale = Resources.getSystem().configuration.locale ?: Locale.ENGLISH
            for (key in keys(locale)) translations[key]?.let { return it }
        }
        // A later system preference may be supported; if none is, use English.
        return translations.getValue("en")
    }
}
