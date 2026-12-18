package dev.embersmith.app.data.workspace

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class WorkspaceFile(
    val path: String,
    val size: Long = 0,
    val directory: Boolean = false,
) {
    val image: Boolean get() = !directory && SafWorkspaceRepository.isImagePath(path)
}

data class WorkspaceState(
    val treeUri: String? = null,
    val name: String? = null,
    val files: List<WorkspaceFile> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    /** Tree-relative folder currently used as the working directory; empty is the picked root. */
    val directory: String = "",
    /** True for Embersmith-owned app storage, false for a system-picked document tree. */
    val appStorage: Boolean = false,
) {
    val open: Boolean get() = treeUri != null
    val canGoUp: Boolean get() = directory.isNotBlank()
}

/**
 * A working directory the model can inspect and write. It can be a system-picked SAF tree,
 * any subfolder inside that tree, or Embersmith-owned app storage. File access stays relative to
 * the current directory, so changing folder also changes what attach/diff paths mean.
 */
interface WorkspaceRepository {
    val state: StateFlow<WorkspaceState>
    suspend fun open(treeUri: String)
    suspend fun close()
    suspend fun refresh()
    suspend fun read(path: String): String?
    suspend fun write(path: String, text: String): Boolean
    suspend fun delete(path: String): Boolean

    /** Open an Embersmith-owned folder without involving the system picker. */
    suspend fun openAppWorkspace(name: String) = Unit

    /** Enter a child path, `..` for parent, or `/` for the picked tree root. */
    suspend fun setDirectory(path: String) = Unit

    suspend fun createDirectory(path: String): Boolean = false

    /** Raw bytes for image tools; implementations cap the size. */
    suspend fun readBytes(path: String): ByteArray? = null
}

class SafWorkspaceRepository(context: Context) : WorkspaceRepository {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("embersmith_workspace", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    private val _state = MutableStateFlow(WorkspaceState())
    override val state: StateFlow<WorkspaceState> = _state.asStateFlow()

    private var treeRoot: DocumentFile? = null
    private var root: DocumentFile? = null
    private var rootPath: String = ""
    private var index: Map<String, DocumentFile> = emptyMap()
    private var directories: Map<String, DocumentFile> = emptyMap()
    private val treeDirectories = mutableMapOf<String, DocumentFile>()

    init {
        val saved = prefs.getString(KEY_TREE, null)
        if (saved != null) {
            val uri = runCatching { Uri.parse(saved) }.getOrNull()
            val allowed = when (uri?.scheme) {
                "file" -> uri.path?.let { File(it).isDirectory } == true
                "content" -> appContext.contentResolver.persistedUriPermissions.any {
                    it.uri == uri && it.isReadPermission
                }

                else -> false
            }
            if (allowed) {
                val directory = prefs.getString(KEY_DIR, "").orEmpty()
                scope.launch {
                    open(saved)
                    if (directory.isNotBlank()) setDirectory(directory)
                }
            } else {
                prefs.edit().remove(KEY_TREE).remove(KEY_DIR).apply()
            }
        }
    }

    override suspend fun open(treeUri: String) {
        withContext(Dispatchers.IO) {
            mutex.withLock {
            _state.update { it.copy(loading = true, error = null) }
            val uri = runCatching { Uri.parse(treeUri) }.getOrNull()
            if (uri == null) {
                failOpen("That folder could not be opened")
                return@withContext
            }

            val tree = when (uri.scheme) {
                "file" -> {
                    val directory = uri.path?.let(::File)?.takeIf { isAppWorkspace(it) }
                    if (directory != null && !directory.exists()) directory.mkdirs()
                    directory?.let { DocumentFile.fromFile(it) }
                }

                "content" -> {
                    runCatching {
                        appContext.contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                        )
                    }.onFailure {
                        // Some providers grant read only; that is still useful for context.
                        runCatching {
                            appContext.contentResolver.takePersistableUriPermission(
                                uri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION,
                            )
                        }
                    }
                    DocumentFile.fromTreeUri(appContext, uri)
                }

                else -> null
            }

            if (tree == null || !tree.isDirectory) {
                failOpen("That folder is not readable")
                return@withContext
            }

            treeDirectories.clear()
            treeRoot = tree
            indexTree(tree, "", treeUri, uri.scheme == "file")
            }
        }
    }

    private fun failOpen(message: String) {
        treeRoot = null
        root = null
        rootPath = ""
        index = emptyMap()
        directories = emptyMap()
        treeDirectories.clear()
        prefs.edit().remove(KEY_TREE).remove(KEY_DIR).apply()
        _state.value = WorkspaceState(loading = false, error = message)
    }

    private fun isAppWorkspace(directory: File): Boolean = runCatching {
        val target = directory.canonicalFile
        listOfNotNull(appContext.getExternalFilesDir(null), appContext.filesDir)
            .map { File(it, "workspaces").canonicalFile }
            .any { base -> target == base || target.path.startsWith(base.path + File.separator) }
    }.getOrDefault(false)

    override suspend fun openAppWorkspace(name: String) {
        val safe = name.trim()
            .replace(Regex("[^A-Za-z0-9._-]"), "-")
            .trim('-', '.')
            .take(48)
            .ifBlank { "shared" }
        val base = File(appContext.getExternalFilesDir(null) ?: appContext.filesDir, "workspaces")
        val directory = File(base, safe)
        if (!directory.exists() && !directory.mkdirs()) {
            _state.update { it.copy(error = "Could not create the Embersmith workspace") }
            return
        }
        open(Uri.fromFile(directory).toString())
    }

    override suspend fun setDirectory(path: String) {
        withContext(Dispatchers.IO) {
            mutex.withLock {
            val tree = treeRoot ?: return@withContext
            val targetPath = targetDirectory(path)
            val target = if (targetPath.isEmpty()) {
                tree
            } else {
                treeDirectories[targetPath] ?: findByPath(tree, targetPath)
            }
            if (target == null || !target.isDirectory) {
                _state.update { it.copy(error = "No folder at $path") }
                return@withContext
            }
            indexTree(target, targetPath, _state.value.treeUri.orEmpty(), _state.value.appStorage)
            }
        }
    }

    private fun targetDirectory(path: String): String {
        val trimmed = path.trim()
        if (trimmed == "/") return ""
        if (trimmed == "..") return rootPath.substringBeforeLast('/', "")
        if (trimmed.isBlank() || trimmed == ".") return rootPath
        if (trimmed.startsWith("/")) return trimmed.trim('/')
        val relative = trimmed.trim('/')
        return if (rootPath.isEmpty()) relative else "$rootPath/$relative"
    }

    private fun findByPath(tree: DocumentFile, path: String): DocumentFile? {
        var current: DocumentFile? = tree
        path.split('/').filter { it.isNotBlank() }.forEach { segment ->
            if (segment == "..") return null
            current = current?.findFile(segment)
        }
        return current
    }

    /** Rebuild the file index with paths relative to the new working directory. */
    private fun indexTree(tree: DocumentFile, directory: String, treeUri: String, appStorage: Boolean) {
        root = tree
        rootPath = directory
        val files = mutableListOf<WorkspaceFile>()
        val docs = mutableMapOf<String, DocumentFile>()
        val dirs = mutableMapOf<String, DocumentFile>()
        walk(tree, "", directory, files, docs, dirs, depth = 0)

        index = docs
        directories = dirs
        prefs.edit().putString(KEY_TREE, treeUri).putString(KEY_DIR, directory).apply()
        _state.value = WorkspaceState(
            treeUri = treeUri,
            name = tree.name?.takeIf { it.isNotBlank() } ?: "Workspace",
            files = files.sortedWith(compareBy({ !it.directory }, { it.path.lowercase() })),
            loading = false,
            directory = directory,
            appStorage = appStorage,
        )
    }

    override suspend fun close() {
        withContext(Dispatchers.IO) {
            mutex.withLock {
            treeRoot = null
            root = null
            rootPath = ""
            index = emptyMap()
            directories = emptyMap()
            treeDirectories.clear()
            prefs.edit().remove(KEY_TREE).remove(KEY_DIR).apply()
            _state.value = WorkspaceState()
            }
        }
    }

    override suspend fun refresh() {
        withContext(Dispatchers.IO) {
            mutex.withLock {
            val current = root ?: return@withContext
            _state.update { it.copy(loading = true, error = null) }
            indexTree(current, rootPath, _state.value.treeUri.orEmpty(), _state.value.appStorage)
            }
        }
    }

    override suspend fun read(path: String): String? = withContext(Dispatchers.IO) {
        mutex.withLock {
        val doc = index[path] ?: return@withContext null
        if (doc.length() > MAX_FILE_BYTES) {
            _state.update { it.copy(error = "$path is too large to read (over 256 KB)") }
            return@withContext null
        }
        val bytes = runCatching { readBounded(doc, MAX_FILE_BYTES) }.getOrNull()
        if (bytes == null) {
            _state.update { it.copy(error = "Could not read $path or it is over 256 KB") }
            return@withContext null
        }
        if (bytes.take(4096).any { it == 0.toByte() }) {
            _state.update { it.copy(error = "$path looks binary") }
            return@withContext null
        }
        String(bytes, Charsets.UTF_8)
        }
    }

    override suspend fun readBytes(path: String): ByteArray? = withContext(Dispatchers.IO) {
        mutex.withLock {
        val doc = index[path] ?: return@withContext null
        if (doc.length() > MAX_IMAGE_BYTES) {
            _state.update { it.copy(error = "$path is too large for an image (over 8 MB)") }
            return@withContext null
        }
        val bytes = runCatching { readBounded(doc, MAX_IMAGE_BYTES) }.getOrNull()
        if (bytes == null) {
            _state.update { it.copy(error = "Could not read $path or it is over 8 MB") }
        }
        bytes
        }
    }

    override suspend fun write(path: String, text: String): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
        runCatching {
            val existing = index[path]
            val doc = existing ?: create(path)
            if (doc == null) {
                _state.update { it.copy(error = "Could not create $path") }
                return@withContext false
            }
            appContext.contentResolver.openOutputStream(doc.uri, "wt")?.use { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
            } ?: return@withContext false
            if (existing == null) {
                index = index + (path to doc)
                val file = WorkspaceFile(path, text.toByteArray().size.toLong())
                _state.update { state ->
                    state.copy(files = (state.files + file).sortedBy { it.path.lowercase() })
                }
            }
            true
        }.getOrElse {
            _state.update { it.copy(error = "Could not write $path") }
            false
        }
        }
    }

    override suspend fun createDirectory(path: String): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
        if (!safeRelativePath(path)) return@withContext false
        val name = path.substringAfterLast('/')
        val parentPath = path.substringBeforeLast('/', "")
        val parent = if (parentPath.isEmpty()) root else directories[parentPath]
        if (parent == null || name.isBlank()) return@withContext false

        val created = runCatching {
            parent.findFile(name)?.takeIf { it.isDirectory } ?: parent.createDirectory(name)
        }.getOrNull()
        val currentRoot = root
        if (created != null && currentRoot != null) {
            indexTree(currentRoot, rootPath, _state.value.treeUri.orEmpty(), _state.value.appStorage)
        }
        created != null
        }
    }

    override suspend fun delete(path: String): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
        val doc = index[path]
        if (doc == null) {
            _state.update { it.copy(error = "No file at $path") }
            return@withContext false
        }
        val deleted = runCatching { doc.delete() }.getOrDefault(false)
        if (deleted) {
            index = index - path
            _state.update { state -> state.copy(files = state.files.filterNot { it.path == path }) }
        }
        deleted
        }
    }

    /** Reads at most [limit] bytes even when a document provider reports no useful length. */
    private fun readBounded(doc: DocumentFile, limit: Long): ByteArray? {
        appContext.contentResolver.openInputStream(doc.uri)?.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0L
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                if (total > limit) return null
                output.write(buffer, 0, count)
            }
            return output.toByteArray()
        }
        return null
    }

    private fun create(path: String): DocumentFile? {
        if (!safeRelativePath(path)) return null
        val name = path.substringAfterLast('/')
        if (name.isBlank()) return null
        val parentPath = path.substringBeforeLast('/', "")
        val parent = if (parentPath.isEmpty()) root else directories[parentPath]
        return parent?.createFile(mimeFor(name), name)
    }

    private fun mimeFor(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "kt", "kts" -> "text/x-kotlin"
        "java" -> "text/x-java"
        "xml" -> "text/xml"
        "json" -> "application/json"
        "gradle" -> "text/plain"
        "md" -> "text/markdown"
        "yml", "yaml" -> "text/yaml"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        else -> "text/plain"
    }

    /**
     * A bounded recursive listing. Build directories, caches and non-image binaries are
     * skipped: source and images are useful to the model, build output is not.
     */
    private fun walk(
        dir: DocumentFile,
        prefix: String,
        treePrefix: String,
        out: MutableList<WorkspaceFile>,
        docs: MutableMap<String, DocumentFile>,
        dirs: MutableMap<String, DocumentFile>,
        depth: Int,
    ) {
        if (depth > 14 || out.size >= MAX_FILES) return
        val children = runCatching { dir.listFiles() }.getOrNull().orEmpty()
            .sortedBy { it.name.orEmpty().lowercase() }
        for (child in children) {
            if (out.size >= MAX_FILES) return
            val name = child.name?.takeIf { it.isNotBlank() } ?: continue
            val path = if (prefix.isEmpty()) name else "$prefix/$name"
            val treePath = if (treePrefix.isEmpty()) path else "$treePrefix/$path"
            if (child.isDirectory) {
                if (name.lowercase() in SKIP_DIRS) continue
                dirs[path] = child
                treeDirectories[treePath] = child
                out += WorkspaceFile(path, directory = true)
                walk(child, path, treePrefix, out, docs, dirs, depth + 1)
            } else {
                val extension = name.substringAfterLast('.', "").lowercase()
                if (extension in BINARY_EXTENSIONS) continue
                docs[path] = child
                out += WorkspaceFile(path, size = child.length())
            }
        }
    }

    companion object {
        private const val KEY_TREE = "tree_uri"
        private const val KEY_DIR = "directory"
        private const val MAX_FILES = 2000
        private const val MAX_FILE_BYTES = 256 * 1024L
        private const val MAX_IMAGE_BYTES = 8 * 1024 * 1024L

        private val SKIP_DIRS = setOf(
            ".git", ".gradle", ".idea", "build", "node_modules", "__pycache__",
            ".kotlin", "intermediates", "generated", ".cxx", "venv", ".venv",
        )

        private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp")

        private val BINARY_EXTENSIONS = setOf(
            "gif", "ico", "pdf", "zip", "apk", "aar", "jar", "so", "dex", "mp4",
            "mp3", "wav", "ogg", "ttf", "otf", "woff", "woff2", "class", "keystore",
            "jks", "bin", "exe", "dll", "dylib",
        )

        /** A stable id for an attached file, used as a list key. */
        fun key(path: String): String = UUID.nameUUIDFromBytes(path.toByteArray()).toString()

        fun isImagePath(path: String): Boolean =
            File(path).extension.lowercase() in IMAGE_EXTENSIONS

        fun mimeForImage(path: String): String = when (File(path).extension.lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            else -> "image/png"
        }

        internal fun safeRelativePath(path: String): Boolean =
            path.isNotBlank() && !path.startsWith("/") &&
                path.split('/').none { it.isBlank() || it == "." || it == ".." }
    }
}
