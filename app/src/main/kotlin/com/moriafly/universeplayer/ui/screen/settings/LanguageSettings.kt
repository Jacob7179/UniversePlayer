package com.moriafly.universeplayer.ui.screen.settings

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.moriafly.universeplayer.MainActivity
import com.moriafly.universeplayer.R
import com.moriafly.universeplayer.data.settings.AppLocales
import io.github.neoruaa.glasmio.core.IosPageHorizontalPadding
import io.github.neoruaa.glasmio.ui.glasmioGroupedListRowBackground
import java.util.Locale

internal data class LanguageOption(val locale: Locale?, val label: String)

@Composable
internal fun currentLanguageLabel(): String =
    (LocalActivity.current as? MainActivity)?.selectedLanguage?.languageLabel()
        ?: stringResource(R.string.theme_system)

@Composable
internal fun rememberLanguageOptions(): List<LanguageOption> {
    val context = LocalContext.current.applicationContext
    val languages = remember(context) {
        AppLocales.supported(context).map { LanguageOption(it, it.languageLabel()) }.sortedBy { it.label }
    }
    val system = stringResource(R.string.theme_system)
    return remember(languages, system) { listOf(LanguageOption(null, system)) + languages }
}

internal fun LazyListScope.languageSettings(options: List<LanguageOption>) {
    itemsIndexed(options, key = { _, option -> option.locale?.toLanguageTag() ?: "system" }) { index, option ->
        val activity = LocalActivity.current as? MainActivity ?: return@itemsIndexed
        SettingChoice(
            title = option.label,
            isSelected = option.locale == activity.selectedLanguage,
            modifier = Modifier.padding(horizontal = IosPageHorizontalPadding)
                .glasmioGroupedListRowBackground(first = index == 0, last = index == options.lastIndex),
            showTopSeparator = index > 0,
            onSelect = { activity.setAppLanguage(option.locale) },
        )
    }
}

private fun Locale.languageLabel(): String = when (toLanguageTag()) {
    "lzh" -> "文言"
    "zxx" -> "😀"
    "qaa" -> "滚木语"
    "cbk" -> "Chavacano de Zamboanga"
    "qba" -> "Braobans"
    "qbb" -> "Fränggisch"
    "qbe" -> "Galo"
    "qal" -> "Галицка"
    "qam" -> "Høgnorsk"
    "qbd" -> "Cántabru/Montañés"
    "qbc" -> "Säggs’sch"
    "qcc" -> "Viossa"
    "qbg" -> "Andalûh"
    "qbj" -> "Bhs. Indonesia edjaän lama"
    "qbk" -> "Русскій дореформенный"
    "gsw-CH" -> "Schwiizerdütsch"
    "zlm-Arab" -> "بهاس ملايو"
    "ca-ES-valencia" -> "Català (Valencià)"
    "qac" -> "Pirate Speak"
    "qad" -> "ɥsᴉꞁᵷuƎ"
    "qae" -> "Shakespearean English"
    "qaf" -> "Anglish"
    "qag" -> "LOLCAT"
    "qah" -> "三体语"
    "qai" -> "火星文（吙煋攵）"
    "qaj" -> "歌者语"
    "be-Latn" -> "Biełaruskaja"
    "tl" -> "Tagalog"
    "qya" -> "Quenya"
    "tlh" -> "tlhIngan Hol"
    "isv" -> "Medžuslovjansky"
    "jbo" -> "la .lojban."
    "tok" -> "toki pona"
    "pls" -> "Ngiiwà"
    "tzo" -> "Bats’i k’op"
    "got" -> "𐌲𐌿𐍄𐍂𐌰𐌶𐌳𐌰"
    "ovd" -> "Övdalska"
    "vro" -> "Võro"
    "ast" -> "Asturianu"
    "bar" -> "Boarisch"
    "ba" -> "Башҡортса"
    "br" -> "Brezhoneg"
    "cv" -> "Чӑвашла"
    "fy" -> "Frysk"
    "fo" -> "Føroyskt"
    "fur" -> "Furlan"
    "gd" -> "Gàidhlig"
    "haw" -> "ʻŌlelo Hawaiʻi"
    "ig" -> "Asụsụ Igbo"
    "io" -> "Ido"
    "ksh" -> "Kölsch / Ripoarisch"
    "kw" -> "Kernewek"
    "ky" -> "Кыргызча"
    "lb" -> "Lëtzebuergesch"
    "li" -> "Limburgs"
    "lmo" -> "Lombard"
    "nah" -> "Mēxikatlahtōlli"
    "nds" -> "Plattdüütsch"
    "oc" -> "Occitan"
    "rue" -> "Русиньскый"
    "sah" -> "Сахалыы"
    "se" -> "Davvisámegiella"
    "szl" -> "Ślōnski"
    "tt" -> "Татарча"
    "vec" -> "Vèneto"
    "yi" -> "ייִדיש"
    "yo" -> "Yorùbá"
    "zh-Hant-HK" -> "繁體中文（香港）"
    "en" -> "English (US)"
    "fr" -> "Français (France)"
    "de" -> "Deutsch (Deutschland)"
    "es" -> "Español (España)"
    "nl" -> "Nederlands (Nederland)"
    "zh-Hant" -> "繁體中文（台灣）"
    "qak" -> "象形文字"
    "qao" -> "数学"
    "qan" -> "楔形文字"
    "qau" -> "二进制语"
    "qap" -> "Python语"
    "qaq" -> "Java语"
    "qar" -> "C语言"
    "qat" -> "易语言"
    "qax" -> "JavaScript语"
    "qas" -> "弗雷曼语"
    "qav" -> "汇编语"
    "qaw" -> "Rust语"
    "qay" -> "SQL语"
    "qaz" -> "摩斯电码"
    "qbf" -> "盲文"
    "qbh" -> "Brainfuck"
    "qbi" -> "汇编机器码"
    "qbl" -> "LaTeX 语"
    "qbm" -> "正则表达式语"
    "qbp" -> "多斯拉克语"
    "qbq" -> "高等瓦雷利亚语"
    "qbs" -> "古希腊语"
    "yue" -> "粤语口语"
    "qbv" -> "东北话"
    "qbw" -> "四川话"
    "qbx" -> "武汉话"
    "qbn" -> "龙语"
    "qbo" -> "纳美语"
    "qbr" -> "古埃及语"
    "qby" -> "ChatGPT（中文）"
    "qbz" -> "ChatGPT（English）"
    "qca" -> "DeepSeek 语（大肥鱼）"
    else -> getDisplayName(this)
}
