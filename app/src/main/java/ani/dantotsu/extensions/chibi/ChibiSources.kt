package ani.dantotsu.extensions.chibi

import android.graphics.drawable.Drawable
import ani.dantotsu.App
import ani.dantotsu.FileUrl
import ani.dantotsu.parsers.AnimeParser
import ani.dantotsu.parsers.Episode
import ani.dantotsu.parsers.MangaChapter
import ani.dantotsu.parsers.MangaImage
import ani.dantotsu.parsers.MangaParser
import ani.dantotsu.parsers.ShowResponse
import ani.dantotsu.parsers.Subtitle
import ani.dantotsu.parsers.SubtitleType
import ani.dantotsu.parsers.Video as DantotsuVideo
import ani.dantotsu.parsers.VideoContainer
import ani.dantotsu.parsers.VideoExtractor
import ani.dantotsu.parsers.VideoServer
import ani.dantotsu.parsers.VideoType
import ani.dantotsu.util.Logger
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.Video as AniyomiVideo
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import io.chibi.bridge.models.Episode as BridgeEpisode
import io.chibi.bridge.models.Media as BridgeMedia
import io.chibi.bridge.models.Source as BridgeSource
import io.chibi.bridge.models.Video as BridgeVideo
import okhttp3.Headers

/**
 * Anime source executed by the runtime host.
 *
 * Nothing here talks to an extension class directly: every call is an SDK
 * request that the host resolves against the installed Aniyomi extension.
 */
class ChibiAnimeParser(private val source: BridgeSource) : AnimeParser() {

    private val sdk get() = ChibiRuntimeHost.runtime(App.instance ?: App.context!!)

    override val name: String = source.name
    override val saveName: String = "chibi:${source.id}"
    override val hostUrl: String = source.baseUrl
    override val isNSFW: Boolean = source.isNsfw
    override val language: String = source.lang.ifBlank { "English" }
    override val icon: Drawable? = null

    override suspend fun search(query: String): List<ShowResponse> = try {
        sdk.search(ChibiRuntimeHost.BACKEND_ID, source.id, query).list.mapNotNull { media ->
            val link = media.url ?: return@mapNotNull null
            val sAnime = SAnime.create().apply {
                url = link
                title = media.title ?: link
                media.cover?.let { thumbnail_url = it }
                description = media.description
                author = media.author
                artist = media.artist
            }
            ShowResponse(media.title ?: link, link, media.cover ?: "", sAnime)
        }
    } catch (e: Exception) {
        Logger.log("Chibi search failed for $name: ${e.message}")
        emptyList()
    }

    override suspend fun loadEpisodes(
        animeLink: String,
        extra: Map<String, String>?,
        sAnime: SAnime,
    ): List<Episode> = try {
        val detail = sdk.detail(
            ChibiRuntimeHost.BACKEND_ID,
            source.id,
            BridgeMedia(url = animeLink, title = sAnime.title, cover = sAnime.thumbnail_url),
        )
        detail.episodes.mapNotNull { episode ->
            val link = episode.url ?: return@mapNotNull null
            val number = episode.episodeNumber.ifBlank { episode.name ?: link }
            val sEpisode = SEpisode.create().apply {
                url = link
                name = episode.name ?: link
                episode_number = episode.episodeNumber.toFloatOrNull() ?: -1f
                date_upload = episode.dateUpload.toLongOrNull() ?: 0L
                summary = episode.description
                episode.filler?.let { fillermark = it }
                episode.scanlator?.let { scanlator = it }
            }
            Episode(
                number = number,
                link = link,
                title = episode.name,
                description = episode.description,
                isFiller = episode.filler ?: false,
                sEpisode = sEpisode,
            )
        }
    } catch (e: Exception) {
        Logger.log("Chibi episode list failed for $name: ${e.message}")
        emptyList()
    }

    override suspend fun loadVideoServers(
        episodeLink: String,
        extra: Map<String, String>?,
        sEpisode: SEpisode,
    ): List<VideoServer> = try {
        sdk.videoList(
            ChibiRuntimeHost.BACKEND_ID,
            source.id,
            BridgeEpisode(url = episodeLink, name = sEpisode.name),
        ).mapIndexed { index, video -> videoToServer(video, index) }
    } catch (e: Exception) {
        Logger.log("Chibi video list failed for $name: ${e.message}")
        emptyList()
    }

    override suspend fun getVideoExtractor(server: VideoServer): VideoExtractor? =
        server.video?.let { ChibiVideoExtractor(server) }

    private fun videoToServer(video: BridgeVideo, index: Int): VideoServer {
        val label = video.quality.ifBlank { video.title ?: "" }.ifBlank { "Server ${index + 1}" }
        return VideoServer(
            name = label,
            embedUrl = video.url,
            extraData = video.headers,
            video = AniyomiVideo(
                videoUrl = video.url,
                videoTitle = video.title ?: "",
                resolution = video.quality.filter { it.isDigit() }.toIntOrNull(),
                headers = video.headers?.toOkHttpHeaders(),
            ),
        )
    }
}

/** Manga source executed by the runtime host. */
class ChibiMangaParser(private val source: BridgeSource) : MangaParser() {

    private val sdk get() = ChibiRuntimeHost.runtime(App.instance ?: App.context!!)

    override val name: String = source.name
    override val saveName: String = "chibi:${source.id}"
    override val hostUrl: String = source.baseUrl
    override val isNSFW: Boolean = source.isNsfw
    override val language: String = source.lang.ifBlank { "English" }
    override val icon: Drawable? = null

    override suspend fun search(query: String): List<ShowResponse> = try {
        sdk.search(ChibiRuntimeHost.BACKEND_ID, source.id, query).list.mapNotNull { media ->
            val link = media.url ?: return@mapNotNull null
            val sManga = SManga.create().apply {
                url = link
                title = media.title ?: link
                media.cover?.let { thumbnail_url = it }
                description = media.description
                author = media.author
                artist = media.artist
            }
            ShowResponse(media.title ?: link, link, media.cover ?: "", sManga)
        }
    } catch (e: Exception) {
        Logger.log("Chibi search failed for $name: ${e.message}")
        emptyList()
    }

    override suspend fun loadChapters(
        mangaLink: String,
        extra: Map<String, String>?,
        sManga: SManga,
    ): List<MangaChapter> = try {
        val detail = sdk.detail(
            ChibiRuntimeHost.BACKEND_ID,
            source.id,
            BridgeMedia(url = mangaLink, title = sManga.title, cover = sManga.thumbnail_url),
        )
        detail.episodes.mapNotNull { chapter ->
            val link = chapter.url ?: return@mapNotNull null
            val number = chapter.episodeNumber.ifBlank { chapter.name ?: link }
            val sChapter = SChapter.create().apply {
                url = link
                name = chapter.name ?: link
                chapter.episodeNumber.toFloatOrNull()?.let { chapter_number = it }
                date_upload = chapter.dateUpload.toLongOrNull() ?: 0L
                chapter.scanlator?.let { scanlator = it }
            }
            MangaChapter(
                number = number,
                link = link,
                title = chapter.name,
                description = chapter.description,
                scanlator = chapter.scanlator ?: "",
                sChapter = sChapter,
                date = chapter.dateUpload.toLongOrNull(),
            )
        }
    } catch (e: Exception) {
        Logger.log("Chibi chapter list failed for $name: ${e.message}")
        emptyList()
    }

    override suspend fun loadImages(chapterLink: String, sChapter: SChapter): List<MangaImage> = try {
        sdk.pageList(
            ChibiRuntimeHost.BACKEND_ID,
            source.id,
            BridgeEpisode(url = chapterLink, name = sChapter.name),
        ).mapIndexed { index, pageUrl ->
            MangaImage(
                url = FileUrl(pageUrl.url, pageUrl.headers ?: emptyMap()),
                page = Page(index, pageUrl.url, pageUrl.url),
            )
        }
    } catch (e: Exception) {
        Logger.log("Chibi page list failed for $name: ${e.message}")
        emptyList()
    }
}

/**
 * Serves the video URLs the host already extracted. The host returns playable
 * links, so no scraping happens on this side.
 */
class ChibiVideoExtractor(override val server: VideoServer) : VideoExtractor() {

    override suspend fun extract(): VideoContainer {
        val video = server.video ?: return VideoContainer(emptyList())
        val headers = video.headers?.toMap().orEmpty()
        return VideoContainer(
            videos = listOf(
                DantotsuVideo(
                    quality = video.resolution,
                    format = videoType(video.url),
                    file = FileUrl(video.url, headers),
                    size = null,
                    extraNote = video.videoTitle.ifBlank { null },
                ),
            ),
            subtitles = video.subtitleTracks.map { track ->
                Subtitle(track.lang, track.url, subtitleType(track.url))
            },
            audioTracks = video.audioTracks,
        )
    }

    private fun videoType(url: String): VideoType = when {
        url.contains(".m3u8", ignoreCase = true) -> VideoType.M3U8
        url.contains(".mpd", ignoreCase = true) -> VideoType.DASH
        else -> VideoType.CONTAINER
    }

    private fun subtitleType(url: String): SubtitleType = when {
        url.contains(".ass", ignoreCase = true) -> SubtitleType.ASS
        url.contains(".srt", ignoreCase = true) -> SubtitleType.SRT
        url.contains(".vtt", ignoreCase = true) -> SubtitleType.VTT
        else -> SubtitleType.UNKNOWN
    }
}

private fun Map<String, String>.toOkHttpHeaders(): Headers {
    val builder = Headers.Builder()
    forEach { (name, value) -> builder.add(name, value) }
    return builder.build()
}
