package com.autokeyboard.engine

private val hindi = mapOf("namaste" to "नमस्ते", "aap" to "आप","kaise" to "कैसे","kaisi" to "कैसी",
    "ho" to "हो","hai" to "है","hain" to "हैं","kya" to "क्या","theek" to "ठीक","thik" to "ठीक",
    "main" to "मैं","mein" to "में","kab" to "कब","kal" to "कल","aaj" to "आज","abhi" to "अभी",
    "nahi" to "नहीं","nahin" to "नहीं","haan" to "हाँ","acha" to "अच्छा","achha" to "अच्छा",
    "bahut" to "बहुत","dhanyavaad" to "धन्यवाद","dhanyawad" to "धन्यवाद","shukriya" to "शुक्रिया",
    "tum" to "तुम","mera" to "मेरा","meri" to "मेरी","mujhe" to "मुझे","naam" to "नाम",
    "kar" to "कर","raha" to "रहा","rahi" to "रही","rahe" to "रहे","hu" to "हूँ","hoon" to "हूँ",
    "kahan" to "कहाँ","kyun" to "क्यों","kyon" to "क्यों","yaar" to "यार","milte" to "मिलते",
    "pyaar" to "प्यार","aur" to "और","se" to "से","ko" to "को","ke" to "के","ki" to "की",
    "ka" to "का","apna" to "अपना","dost" to "दोस्त","ghar" to "घर","ji" to "जी","chalo" to "चलो")
private val consonants = "kh:ख gh:घ chh:छ ch:च jh:झ th:थ dh:ध ph:फ bh:भ sh:श k:क g:ग c:क j:ज t:त d:द n:न p:प b:ब m:म y:य r:र l:ल v:व w:व s:स h:ह f:फ़ z:ज़ q:क़ x:क्स".split(" ")
    .associate { it.substringBefore(":") to it.substringAfter(":") }
private val vowels = mapOf("aa" to "आा","ai" to "ऐै","au" to "औौ","ee" to "ईी","ii" to "ईी",
    "oo" to "ऊू","uu" to "ऊू","a" to "अ","i" to "इि","u" to "उु","e" to "एे","o" to "ओो")
fun transliterate(input: String): String {
    val s = input.lowercase()
    hindi[s]?.let { return it }
    return buildString {
        var i = 0
        var lastC = false
        while (i < s.length) {
            val part = (minOf(3,s.length-i) downTo 1).map { s.substring(i,i+it) }
                .firstOrNull { it in consonants || it in vowels } ?: s[i].toString()
            when (part) {
                in vowels -> append(vowels.getValue(part).let { if (lastC) it.drop(1) else it.take(1) })
                in consonants -> { if (lastC) append("्"); append(consonants[part]) }
                else -> append(part)
            }
            lastC = part in consonants
            i += part.length
        }
    }
}
private val splitWords = Regex("[^\\p{L}\\p{M}]+")
fun languageOf(text: String): String {
    val devanagari = text.any { it in 'ऀ'..'ॿ' }
    val roman = text.any { it.lowercaseChar() in 'a'..'z' }
    return when {
        devanagari && roman -> "Hinglish"
        devanagari -> "Hindi"
        text.lowercase().split(splitWords).any { it in hindi && it !in listOf("main","ka","se") } -> "Hinglish"
        roman -> "English"
        else -> "original language"
    }
}
val emojiGroups = linkedMapOf(
    "Faces" to "😀:happy 😊:smile 😂:laugh 🥹:touched 😍:love 😎:cool 😘:kiss 🤔:think 😭:cry 😢:sad 😡:angry 🥳:party 🤗:hug 😴:sleep",
    "Hands" to "🙂:okay 👍:yes 👎:no 👋:hello 🙏:thanks 👏:congrats 🤝:deal 👌:perfect 💪:strong ✌️:peace",
    "Hearts" to "❤️:love 🧡:orange 💛:yellow 💚:green 💙:blue 💜:purple 🖤:black 🤍:white 💔:broken",
    "Life" to "🔥:fire ✨:sparkles 🎉:celebrate 🎂:birthday 🎁:gift 🌹:rose ☀️:morning 🌙:night ☕:coffee 🍕:pizza 🏠:home 🚗:car ✈️:plane ✅:done 🐶:dog 🐱:cat 🌧️:rain"
).mapValues { (_,s) -> s.split(' ').associate { it.substringBefore(':') to it.substringAfter(':') } }
private val emojiByWord = emojiGroups.values.flatMap { it.entries }.associate { it.value to it.key }
private val next = mapOf("good" to "morning night luck", "how" to "are is was", "thank" to "you you so",
    "thank you" to "so for very", "see" to "you the if", "are" to "you we they", "i" to "am will have",
    "you" to "are can have", "please" to "let send share", "let" to "me us them", "can" to "you we I",
    "will" to "be send do", "to" to "the you be", "aap" to "kaise kya kab", "kaise" to "ho hain",
    "kya" to "kar hua hai", "milte" to "hain hai", "आप" to "कैसे कहाँ कब", "कैसे" to "हैं हो", "मैं" to "ठीक हूँ")
private val common = ("the of to and a in is it that you for on with this are be have from or was not at as your " +
    "hello hi how good morning evening night today tomorrow yesterday later soon happy birthday thanks thank what " +
    "when where which why please help let me know will can could would should we they she he my our their about " +
    "there here really very sorry sure okay yes great fine work time home school love see call send come meeting " +
    "message email going well welcome done getting right back now need want like think hope free friend best regards " +
    "congratulations coffee lunch dinner meet one before after").split(' ')

fun wordTail(text: String) = text.takeLastWhile { it.isLetter() || it.category in listOf(
    CharCategory.NON_SPACING_MARK,CharCategory.COMBINING_SPACING_MARK) }.takeLast(40)

class Lexicon(words: List<String> = emptyList()) {
    private val english = (common + words).toSet()
    private val index = english.groupBy { it.take(2) }
    private val fixes = mapOf("teh" to "the","adn" to "and","thier" to "their","recieve" to "receive",
        "tommorow" to "tomorrow","definately" to "definitely","wierd" to "weird","helo" to "hello",
        "writting" to "writing","freind" to "friend","whats" to "what’s","dont" to "don’t","im" to "I’m")
    fun correction(s: String, personal: List<String>): String? {
        val w = s.lowercase()
        if (w in english || w in hindi || personal.any { it.equals(w,true) }) return null
        return fixes[w]?.matchCase(s)
    }
    private fun String.matchCase(w: String) = if (w.firstOrNull()?.isUpperCase()==true) replaceFirstChar { it.uppercase() } else this
    fun suggest(text: String, lang: String, personal: List<String>): List<String> {
        val raw = wordTail(text)
        val w = raw.lowercase()
        val context = text.dropLast(raw.length).trimEnd().lowercase().split(splitWords)
        val prior = context.lastOrNull().orEmpty()
        val predicted = (next[context.takeLast(2).joinToString(" ")] ?: next[prior]).orEmpty().split(' ')
        val local = when {
            lang == languages[2] -> hindi.values
            lang != languages[0] || languageOf(text) == "Hinglish" -> hindi.keys
            else -> emptyList()
        }
        val result = linkedSetOf<String>()
        if (w.isNotEmpty()) {
            if (lang == languages[3]) result.add(transliterate(w))
            correction(raw,personal)?.let { result.add(it) }
        }
        emojiByWord[w.ifEmpty { prior }]?.let { result.add(it) }
        val matches = if (w.length >= 2) index[w.take(2)].orEmpty() else common
        val pool = sequenceOf(personal, predicted, local, matches)
        pool.flatMap { it.asSequence() }.filter { it.isNotBlank() && it.startsWith(w,true) && !it.equals(w,true) }
            .map { it.matchCase(raw) }.take(8).forEach(result::add)
        if (w.length in 4..18 && w !in english && result.size < 3) {
            matches.asSequence().filter { oneEdit(w,it) }.take(3).forEach(result::add)
        }
        return result.take(3)
    }
    fun swipe(path: String): String? {
        if (path.length < 3) return null
        return (common + hindi.keys).filter { it.length >= 3 && it.first() == path.first() && it.last() == path.last() }
            .filter { word ->
                var pos = 0
                word.all { c -> path.indexOf(c,pos).also { pos = it.coerceAtLeast(0) } >= 0 }
            }.maxByOrNull { it.length }
    }
}
private fun oneEdit(a: String,b: String): Boolean {
    if (kotlin.math.abs(a.length-b.length)>1) return false
    val i = a.commonPrefixWith(b).length
    return when {
        a.length > b.length -> a.drop(i+1)==b.drop(i)
        b.length > a.length -> b.drop(i+1)==a.drop(i)
        else -> a.drop(i+1)==b.drop(i+1) || (i+1 < a.length && a[i]==b[i+1] &&
            a[i+1]==b[i] && a.drop(i+2)==b.drop(i+2))
    }
}
