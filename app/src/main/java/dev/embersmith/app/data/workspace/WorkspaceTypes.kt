package dev.embersmith.app.data.workspace

/**
 * One file type offered when creating a file in the workspace. Embersmith can create any
 * text file: the list is a convenience, and an unknown extension still falls back to
 * `text/plain` instead of being refused.
 */
data class WorkspaceFileType(
    val label: String,
    val extension: String,
    val mime: String,
) {
    val displayName: String get() = if (extension.isEmpty()) label else "$label (.$extension)"
}

/** Extension → MIME mapping and the type list used by the new-file dialog. */
object WorkspaceTypes {

    const val CUSTOM_LABEL = "Custom"

    /** Ordered roughly by how often a coding agent creates them. */
    val COMMON_TYPES: List<WorkspaceFileType> = listOf(
        WorkspaceFileType("Kotlin", "kt", "text/x-kotlin"),
        WorkspaceFileType("Python", "py", "text/x-python"),
        WorkspaceFileType("HTML", "html", "text/html"),
        WorkspaceFileType("JavaScript", "js", "text/javascript"),
        WorkspaceFileType("TypeScript", "ts", "text/typescript"),
        WorkspaceFileType("JSON", "json", "application/json"),
        WorkspaceFileType("Markdown", "md", "text/markdown"),
        WorkspaceFileType("CSS", "css", "text/css"),
        WorkspaceFileType("Java", "java", "text/x-java"),
        WorkspaceFileType("XML", "xml", "text/xml"),
        WorkspaceFileType("YAML", "yaml", "text/yaml"),
        WorkspaceFileType("SQL", "sql", "text/x-sql"),
        WorkspaceFileType("Shell", "sh", "text/x-shellscript"),
        WorkspaceFileType("Go", "go", "text/x-go"),
        WorkspaceFileType("Rust", "rs", "text/x-rust"),
        WorkspaceFileType("C", "c", "text/x-c"),
        WorkspaceFileType("C++", "cpp", "text/x-c++"),
        WorkspaceFileType("Ruby", "rb", "text/x-ruby"),
        WorkspaceFileType("PHP", "php", "text/x-php"),
        WorkspaceFileType("Swift", "swift", "text/x-swift"),
        WorkspaceFileType("Dart", "dart", "text/x-dart"),
        WorkspaceFileType("Lua", "lua", "text/x-lua"),
        WorkspaceFileType("TOML", "toml", "application/toml"),
        WorkspaceFileType("INI", "ini", "text/plain"),
        WorkspaceFileType("CSV", "csv", "text/csv"),
        WorkspaceFileType("Protobuf", "proto", "text/plain"),
        WorkspaceFileType("GraphQL", "graphql", "application/graphql"),
        WorkspaceFileType("Plain text", "txt", "text/plain"),
    )

    private val byExtension: Map<String, WorkspaceFileType> =
        COMMON_TYPES.associateBy { it.extension.lowercase() }

    private val mimes: Map<String, String> = mapOf(
        "kts" to "text/x-kotlin",
        "gradle" to "text/plain",
        "toml" to "application/toml",
        "yml" to "text/yaml",
        "htm" to "text/html",
        "mjs" to "text/javascript",
        "cjs" to "text/javascript",
        "jsx" to "text/javascript",
        "tsx" to "text/typescript",
        "mdx" to "text/markdown",
        "scss" to "text/css",
        "less" to "text/css",
        "kt" to "text/x-kotlin",
        "py" to "text/x-python",
        "sh" to "text/x-shellscript",
        "bash" to "text/x-shellscript",
        "zsh" to "text/x-shellscript",
        "bat" to "text/plain",
        "ps1" to "text/plain",
        "env" to "text/plain",
        "ini" to "text/plain",
        "cfg" to "text/plain",
        "conf" to "text/plain",
        "properties" to "text/plain",
        "log" to "text/plain",
        "srt" to "text/plain",
        "tex" to "text/plain",
        "r" to "text/plain",
        "pl" to "text/plain",
        "scala" to "text/plain",
        "groovy" to "text/plain",
        "h" to "text/x-c",
        "hpp" to "text/x-c++",
        "cc" to "text/x-c++",
        "cs" to "text/plain",
        "ex" to "text/plain",
        "exs" to "text/plain",
        "erl" to "text/plain",
        "hs" to "text/plain",
        "clj" to "text/plain",
        "vim" to "text/plain",
        "png" to "image/png",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "webp" to "image/webp",
        "gif" to "image/gif",
        "svg" to "image/svg+xml",
        "pdf" to "application/pdf",
        "zip" to "application/zip",
    )

    /** MIME for a file name; unknown extensions are plain text so any text file can be made. */
    fun mimeFor(name: String): String {
        val extension = name.substringAfterLast('.', "").lowercase()
        return mimes[extension] ?: byExtension[extension]?.mime ?: "text/plain"
    }

    fun typeFor(extension: String): WorkspaceFileType? =
        byExtension[extension.lowercase().removePrefix(".")]

    /**
     * Applies the chosen extension to a typed name. A name that already has an extension
     * (any dot in the last segment) is kept as typed, so "notes.md" never becomes "notes.md.txt".
     */
    fun pathWithExtension(name: String, extension: String): String {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return trimmed
        val lastSegment = trimmed.substringAfterLast('/')
        if (lastSegment.contains('.')) return trimmed
        val ext = extension.trim().removePrefix(".").trim()
        return if (ext.isEmpty()) trimmed else "$trimmed.$ext"
    }
}
