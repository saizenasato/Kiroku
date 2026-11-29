package ani.dantotsu.parsers

import ani.dantotsu.Lazier
import ani.dantotsu.extensions.chibi.ChibiMangaParser
import ani.dantotsu.extensions.chibi.ChibiRuntimeHost
import ani.dantotsu.lazyList
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import eu.kanade.tachiyomi.extension.manga.model.MangaExtension
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

object MangaSources : MangaReadSources() {
    override var list: List<Lazier<BaseParser>> = emptyList()
    var pinnedMangaSources: List<String> = emptyList()
    @Volatile
    var isInitialized = false

    @Volatile
    private var installedExtensions: List<MangaExtension.Installed> = emptyList()

    suspend fun init(fromExtensions: StateFlow<List<MangaExtension.Installed>>) {
        pinnedMangaSources =
            PrefManager.getNullableVal<List<String>>(PrefName.MangaSourcesOrder, null)
                ?: emptyList()

        // Initialize with the first value from StateFlow
        val initialExtensions = fromExtensions.first()
        installedExtensions = initialExtensions
        list = buildSourceList(initialExtensions)
        isInitialized = true

        // Update as StateFlow emits new values
        fromExtensions.collect { extensions ->
            installedExtensions = extensions
            list = buildSourceList(extensions)
        }
    }

    /** Rebuilds the source list after the runtime host reported new sources. */
    fun refresh() {
        if (!isInitialized) return
        list = buildSourceList(installedExtensions)
    }

    private fun buildSourceList(
        extensions: List<MangaExtension.Installed>
    ): List<Lazier<BaseParser>> = sortPinnedMangaSources(
        createParsersFromExtensions(extensions) + createParsersFromChibi(),
        pinnedMangaSources
    ) + Lazier({ OfflineMangaParser() }, "Downloaded")

    /** Sources installed in the Chibi runtime host (Aniyomi/Tachiyomi extensions). */
    private fun createParsersFromChibi(): List<Lazier<BaseParser>> =
        ChibiRuntimeHost.mangaSources.value.map { source ->
            Lazier({ ChibiMangaParser(source) }, source.name)
        }

    fun performReorderMangaSources() {
        //remove the downloaded source from the list to avoid duplicates
        list = list.filter { it.name != "Downloaded" }
        list = sortPinnedMangaSources(list, pinnedMangaSources) + Lazier(
            { OfflineMangaParser() },
            "Downloaded"
        )
    }

    private fun createParsersFromExtensions(extensions: List<MangaExtension.Installed>): List<Lazier<BaseParser>> {
        return extensions.map { extension ->
            val name = extension.name
            Lazier({ DynamicMangaParser(extension) }, name)
        }
    }

    private fun sortPinnedMangaSources(
        sources: List<Lazier<BaseParser>>,
        pinnedMangaSources: List<String>
    ): List<Lazier<BaseParser>> {
        val pinnedSourcesMap = sources.filter { pinnedMangaSources.contains(it.name) }
            .associateBy { it.name }
        val orderedPinnedSources = pinnedMangaSources.mapNotNull { name ->
            pinnedSourcesMap[name]
        }
        val unpinnedSources = sources.filterNot { pinnedMangaSources.contains(it.name) }
        return orderedPinnedSources + unpinnedSources
    }
}

object HMangaSources : MangaReadSources() {
    private val aList: List<Lazier<BaseParser>> = lazyList()
    override val list = listOf(aList, MangaSources.list).flatten()
}
