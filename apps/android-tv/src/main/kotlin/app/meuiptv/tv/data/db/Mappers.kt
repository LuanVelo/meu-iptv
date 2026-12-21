package app.meuiptv.tv.data.db

import app.meuiptv.core.model.Kind
import app.meuiptv.core.model.MediaItem
import app.meuiptv.core.search.TextNormalizer

private const val SEP = '\u001F'
private const val PAIR = '\u001E'

private fun List<String>.join() = joinToString(SEP.toString())
private fun String.splitList() = if (isEmpty()) emptyList() else split(SEP)

fun MediaItem.toEntity(sort: Int, epgKey: String? = null) = ItemEntity(
    id = id, kind = kind.name, name = name, nameKey = TextNormalizer.normalize(name),
    categoryId = categoryId, categories = categories.join(), logo = logo, quality = quality,
    tags = tags.join(), channelNumber = channelNumber,
    headers = headers.entries.joinToString(PAIR.toString()) { "${it.key}$SEP${it.value}" },
    streamUrl = streamUrl, fallbackUrl = fallbackUrl, epgChannelId = epgChannelId, epgKey = epgKey,
    remoteId = remoteId, rating = rating, plot = plot, year = year, seriesTitle = seriesTitle,
    season = season, episode = episode, poster = poster, backdrop = backdrop, sort = sort,
)

fun ItemEntity.toModel() = MediaItem(
    id = id, kind = Kind.valueOf(kind), name = name, categoryId = categoryId,
    categories = categories.splitList(), logo = logo, quality = quality, tags = tags.splitList(),
    channelNumber = channelNumber,
    headers = if (headers.isEmpty()) emptyMap() else headers.split(PAIR).associate { it.substringBefore(SEP) to it.substringAfter(SEP) },
    // Vindo do banco, epgChannelId já é a chave CASADA com o EPG (EpgMatcher), não o tvg-id cru.
    streamUrl = streamUrl, fallbackUrl = fallbackUrl, epgChannelId = epgKey, remoteId = remoteId,
    rating = rating, plot = plot, year = year, seriesTitle = seriesTitle, season = season, episode = episode,
    poster = poster, backdrop = backdrop,
)
