package com.example.cpprunner

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation

class CppHighlighter : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText =
        TransformedText(highlight(text.text), OffsetMapping.Identity)
}

private val KEYWORD = SpanStyle(color = Color(0xFFC586C0))
private val TYPE = SpanStyle(color = Color(0xFF4EC9B0))
private val STRING = SpanStyle(color = Color(0xFFCE9178))
private val COMMENT = SpanStyle(color = Color(0xFF6A9955))
private val NUMBER = SpanStyle(color = Color(0xFFB5CEA8))
private val PREPROC = SpanStyle(color = Color(0xFFD7BA7D))
private val FUNC = SpanStyle(color = Color(0xFFDCDCAA))

private val KEYWORDS = setOf(
    "alignas", "alignof", "auto", "break", "case", "catch", "class", "concept", "const", "consteval",
    "constexpr", "constinit", "continue", "co_await", "co_return", "co_yield", "decltype", "default",
    "delete", "do", "else", "enum", "explicit", "export", "extern", "false", "final", "for", "friend",
    "goto", "if", "inline", "mutable", "namespace", "new", "noexcept", "nullptr", "operator", "override",
    "private", "protected", "public", "register", "requires", "return", "sizeof", "static",
    "static_assert", "static_cast", "dynamic_cast", "reinterpret_cast", "const_cast", "struct", "switch",
    "template", "this", "thread_local", "throw", "true", "try", "typedef", "typeid", "typename", "union",
    "using", "virtual", "volatile", "while",
)

private val TYPES = setOf(
    "int", "long", "short", "char", "bool", "float", "double", "void", "unsigned", "signed", "wchar_t",
    "char8_t", "char16_t", "char32_t", "size_t", "int8_t", "int16_t", "int32_t", "int64_t", "uint8_t",
    "uint16_t", "uint32_t", "uint64_t", "string", "string_view", "vector", "map", "set", "multiset",
    "multimap", "unordered_map", "unordered_set", "pair", "tuple", "array", "deque", "list", "queue",
    "stack", "priority_queue", "bitset", "optional", "variant",
)

// groups: 1 comment, 2 string/char, 3 preprocessor, 4 number, 5 identifier
private val TOKEN = Regex(
    listOf(
        """(//[^\n]*|/\*[\s\S]*?(?:\*/|\z))""",
        """("(?:\\.|[^"\\\n])*"?|'(?:\\.|[^'\\\n])*'?)""",
        """(^[ \t]*#[^\n]*)""",
        """(\b0[xX][0-9a-fA-F]+[uUlL]*\b|\b\d+(?:\.\d*)?(?:[eE][+-]?\d+)?[fFuUlL]*\b)""",
        """(\b[A-Za-z_]\w*\b)""",
    ).joinToString("|"),
    RegexOption.MULTILINE,
)

fun highlight(src: String): AnnotatedString = buildAnnotatedString {
    append(src)
    for (m in TOKEN.findAll(src)) {
        val style: SpanStyle? = when {
            m.groups[1] != null -> COMMENT
            m.groups[2] != null -> STRING
            m.groups[3] != null -> PREPROC
            m.groups[4] != null -> NUMBER
            else -> {
                val w = m.value
                when {
                    w in KEYWORDS -> KEYWORD
                    w in TYPES -> TYPE
                    src.getOrNull(m.range.last + 1) == '(' -> FUNC
                    else -> null
                }
            }
        }
        if (style != null) addStyle(style, m.range.first, m.range.last + 1)
    }
}
