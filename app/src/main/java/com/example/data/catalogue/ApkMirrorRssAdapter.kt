package com.example.data.catalogue

import com.example.core.store.SafeUrlValidator
import com.example.data.network.NetworkClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.util.Locale

class ApkMirrorRssAdapter(
    private val networkClient: NetworkClient,
    private val feedUrl: String = DEFAULT_FEED_URL,
) {
    suspend fun fetchRecentReleases(limit: Int = 25): Result<List<CatalogueApp>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val xml = networkClient.getString(
                    url = feedUrl,
                    headers = mapOf("Accept" to "application/rss+xml, application/xml, text/xml"),
                    maxRetries = 0,
                )
                parseRssFeed(xml).take(limit)
            }
        }

    companion object {
        const val DEFAULT_FEED_URL = "https://www.apkmirror.com/feed/"
        private val TITLE_BY_REGEX = Regex("""^(.+?)\s+by\s+(.+)$""", RegexOption.IGNORE_CASE)
        private val VERSION_REGEX = Regex("""\s+(\d+(?:\.\d+)+(?:[-._A-Za-z0-9]*)?)$""")
        private val HTML_TAG_REGEX = Regex("""<[^>]+>""")

        fun parseRssFeed(rawXml: String): List<CatalogueApp> {
            if (rawXml.isBlank()) return emptyList()
            val out = mutableListOf<CatalogueApp>()
            try {
                val factory = XmlPullParserFactory.newInstance().apply {
                    isNamespaceAware = false
                }
                val parser = factory.newPullParser()
                parser.setInput(StringReader(rawXml))

                var insideItem = false
                var currentTag = ""
                var title = ""
                var link = ""
                var pubDate = ""
                var description = ""

                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> {
                            currentTag = parser.name.orEmpty().lowercase(Locale.US)
                            if (currentTag == "item") {
                                insideItem = true
                                title = ""
                                link = ""
                                pubDate = ""
                                description = ""
                            }
                        }
                        XmlPullParser.TEXT -> {
                            if (insideItem) {
                                val text = parser.text.orEmpty()
                                when (currentTag) {
                                    "title" -> title += text
                                    "link" -> link += text
                                    "pubdate" -> pubDate += text
                                    "description" -> description += text
                                }
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            val endTag = parser.name.orEmpty().lowercase(Locale.US)
                            if (endTag == "item" && insideItem) {
                                insideItem = false
                                buildItem(title, link, pubDate, description)?.let(out::add)
                            }
                            currentTag = ""
                        }
                    }
                    event = parser.next()
                }
            } catch (_: Exception) {
                return emptyList()
            }
            return out
        }

        private fun buildItem(
            rawTitle: String,
            rawLink: String,
            rawPubDate: String,
            rawDescription: String,
        ): CatalogueApp? {
            val cleanTitle = rawTitle.trim()
            val safeLink = SafeUrlValidator.sanitizeExternalUrl(rawLink.trim()) ?: return null
            if (cleanTitle.isBlank()) return null

            val byMatch = TITLE_BY_REGEX.find(cleanTitle)
            val appAndVersion = byMatch?.groupValues?.get(1)?.trim() ?: cleanTitle
            val developer = byMatch?.groupValues?.get(2)?.trim().orEmpty()
            val verMatch = VERSION_REGEX.find(appAndVersion)
            val version = verMatch?.groupValues?.get(1)?.trim().orEmpty()
            val appName = if (verMatch != null) {
                appAndVersion.removeSuffix(verMatch.value).trim()
            } else {
                appAndVersion
            }.ifBlank { cleanTitle }

            val cleanDesc = rawDescription
                .replace(HTML_TAG_REGEX, " ")
                .replace("&amp;", "&")
                .replace("&nbsp;", " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
                .takeIf { it.isNotBlank() && !it.contains("appeared first on", ignoreCase = true) }
                ?: "Recent signed release listed on APKMirror. Open the official APKMirror page to download."

            val parsedMs = parseRfc822DateMs(rawPubDate)
            val cleanDate = if (parsedMs > 0L) {
                CatalogueNormalizer.formatDateLabel(parsedMs)
            } else {
                rawPubDate.trim().substringBefore(" +").substringBefore(" GMT").trim()
            }
            val slug = safeLink.trimEnd('/').substringAfterLast('/').ifBlank { appName.lowercase(Locale.US) }

            return CatalogueApp(
                stableId = "genuine:${AppClassificationPolicy.SOURCE_APKMIRROR_RSS}:$slug",
                packageName = "",
                name = appName,
                summary = cleanDesc,
                description = cleanDesc,
                versionName = version,
                developer = developer,
                category = "Latest Releases",
                sourceId = AppClassificationPolicy.SOURCE_APKMIRROR_RSS,
                sourceName = "APKMirror RSS",
                classification = AppClassification.GENUINE,
                lastUpdatedLabel = cleanDate,
                lastUpdatedMs = parsedMs,
                compatibilityNote = "Release metadata only • Download in browser",
                webUrl = safeLink,
                supportsDirectDownload = false,
                externalHandoffOnly = true,
                capabilityNote = "Metadata only • Opens APKMirror",
            )
        }

        fun parseRfc822DateMs(raw: String): Long {
            val clean = raw.trim()
            if (clean.isBlank()) return 0L
            val patterns = listOf(
                "EEE, dd MMM yyyy HH:mm:ss Z",
                "EEE, d MMM yyyy HH:mm:ss Z",
                "dd MMM yyyy HH:mm:ss Z",
                "EEE, dd MMM yyyy HH:mm:ss zzz",
            )
            for (pat in patterns) {
                val parsed = runCatching {
                    java.text.SimpleDateFormat(pat, Locale.US).parse(clean)?.time
                }.getOrNull()
                if (parsed != null && parsed > 0L) return parsed
            }
            return 0L
        }
    }
}
