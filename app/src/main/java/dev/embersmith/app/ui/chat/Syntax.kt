package dev.embersmith.app.ui.chat

/**
 * A deliberately small syntax highlighter: enough to make a code block on a phone read
 * as code (keywords, strings, comments, numbers, annotations) without shipping a grammar
 * engine. Unknown languages come back as one plain token.
 */
enum class TokenType { Plain, Keyword, String, Comment, Number, Annotation }

data class SyntaxToken(val text: String, val type: TokenType)

private enum class Lang { CLike, Python, Shell, Json, Sql, Plain }

private fun langOf(language: String?): Lang = when (language?.trim()?.lowercase()) {
    "kt", "kts", "kotlin", "java", "gradle", "groovy", "js", "ts", "javascript",
    "typescript", "c", "cpp", "c++", "cs", "csharp", "go", "golang", "rust", "rs",
    "swift", "dart", "proto", "properties", "toml", "diff" -> if (language.equals("diff", true)) Lang.Plain else Lang.CLike

    "py", "python" -> Lang.Python
    "sh", "bash", "shell", "zsh", "console", "yaml", "yml" -> Lang.Shell
    "json", "jsonc" -> Lang.Json
    "sql" -> Lang.Sql
    else -> Lang.Plain
}

private val C_LIKE_KEYWORDS = setOf(
    "package", "import", "class", "interface", "object", "enum", "fun", "val", "var",
    "data", "sealed", "open", "override", "private", "public", "protected", "internal",
    "abstract", "final", "static", "const", "companion", "suspend", "inline", "lateinit",
    "return", "if", "else", "when", "for", "while", "do", "break", "continue", "try",
    "catch", "finally", "throw", "throws", "new", "this", "super", "null", "true", "false",
    "is", "as", "in", "out", "by", "where", "typealias", "init", "constructor", "get", "set",
    "void", "int", "long", "double", "float", "boolean", "char", "byte", "short", "string",
    "let", "function", "async", "await", "export", "default", "extends", "implements",
    "struct", "impl", "fn", "pub", "mut", "match", "use", "mod", "trait", "interface",
    "switch", "case", "defer", "func", "range", "go", "select", "chan", "map", "self",
)

private val PYTHON_KEYWORDS = setOf(
    "def", "class", "return", "if", "elif", "else", "for", "while", "in", "not", "and",
    "or", "is", "None", "True", "False", "import", "from", "as", "with", "try", "except",
    "finally", "raise", "lambda", "yield", "pass", "break", "continue", "global", "nonlocal",
    "async", "await", "assert", "del", "match", "case", "self",
)

private val SHELL_KEYWORDS = setOf(
    "if", "then", "else", "elif", "fi", "for", "do", "done", "while", "case", "esac",
    "function", "echo", "cd", "export", "source", "exit", "return", "set", "local",
    "sudo", "true", "false",
)

private val JSON_KEYWORDS = setOf("true", "false", "null")

private val SQL_KEYWORDS = setOf(
    "select", "from", "where", "insert", "into", "values", "update", "set", "delete",
    "create", "table", "drop", "alter", "join", "left", "right", "inner", "outer", "on",
    "group", "by", "order", "having", "limit", "offset", "as", "and", "or", "not", "null",
    "is", "in", "distinct", "union", "primary", "key", "foreign", "references", "index",
)

fun tokenize(code: String, language: String?): List<SyntaxToken> {
    val lang = langOf(language)
    if (lang == Lang.Plain) return listOf(SyntaxToken(code, TokenType.Plain))

    val tokens = mutableListOf<SyntaxToken>()
    val plain = StringBuilder()
    fun flush() {
        if (plain.isNotEmpty()) {
            tokens += SyntaxToken(plain.toString(), TokenType.Plain)
            plain.clear()
        }
    }
    fun emit(text: String, type: TokenType) {
        if (text.isEmpty()) return
        flush()
        tokens += SyntaxToken(text, type)
    }

    val n = code.length
    var i = 0
    while (i < n) {
        val c = code[i]
        val next = if (i + 1 < n) code[i + 1] else '\u0000'

        // Comments.
        val lineComment = when (lang) {
            Lang.CLike -> c == '/' && next == '/'
            Lang.Python, Lang.Shell -> c == '#'
            Lang.Sql -> c == '-' && next == '-'
            else -> false
        }
        if (lineComment) {
            val end = code.indexOf('\n', i).let { if (it < 0) n else it }
            emit(code.substring(i, end), TokenType.Comment)
            i = end
            continue
        }
        if (lang == Lang.CLike && c == '/' && next == '*') {
            val close = code.indexOf("*/", i + 2)
            val end = if (close < 0) n else close + 2
            emit(code.substring(i, end), TokenType.Comment)
            i = end
            continue
        }

        // Triple-quoted strings (Kotlin raw strings and Python docstrings).
        if (c == '"' && i + 2 < n && code[i + 1] == '"' && code[i + 2] == '"' &&
            (lang == Lang.CLike || lang == Lang.Python)
        ) {
            val close = code.indexOf("\"\"\"", i + 3)
            val end = if (close < 0) n else close + 3
            emit(code.substring(i, end), TokenType.String)
            i = end
            continue
        }

        // Single-line strings.
        if (c == '"' || (c == '\'' && lang != Lang.Json)) {
            var j = i + 1
            var closed = false
            while (j < n) {
                val ch = code[j]
                if (ch == '\\' && lang != Lang.Shell && j + 1 < n) {
                    j += 2
                    continue
                }
                if (ch == c) {
                    j += 1
                    closed = true
                    break
                }
                if (ch == '\n') break
                j += 1
            }
            if (closed) {
                emit(code.substring(i, j), TokenType.String)
                i = j
                continue
            }
        }

        // Annotations like @Composable or @Serializable.
        if (c == '@' && lang == Lang.CLike) {
            var j = i + 1
            while (j < n && (code[j].isLetterOrDigit() || code[j] == '_')) j += 1
            if (j > i + 1) {
                emit(code.substring(i, j), TokenType.Annotation)
                i = j
                continue
            }
        }

        // Numbers.
        if (c.isDigit() && (i == 0 || !isIdentChar(code[i - 1]))) {
            var j = i + 1
            while (j < n && (code[j].isLetterOrDigit() || code[j] == '.' || code[j] == '_')) j += 1
            emit(code.substring(i, j), TokenType.Number)
            i = j
            continue
        }

        // Identifiers and keywords.
        if (c.isLetter() || c == '_') {
            var j = i + 1
            while (j < n && isIdentChar(code[j])) j += 1
            val word = code.substring(i, j)
            val keyword = when (lang) {
                Lang.CLike -> word in C_LIKE_KEYWORDS
                Lang.Python -> word in PYTHON_KEYWORDS
                Lang.Shell -> word in SHELL_KEYWORDS
                Lang.Json -> word in JSON_KEYWORDS
                Lang.Sql -> word.lowercase() in SQL_KEYWORDS
                Lang.Plain -> false
            }
            if (keyword) emit(word, TokenType.Keyword) else plain.append(word)
            i = j
            continue
        }

        plain.append(c)
        i += 1
    }
    flush()
    return tokens
}

private fun isIdentChar(c: Char): Boolean = c.isLetterOrDigit() || c == '_'
