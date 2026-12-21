package app.meuiptv.tv.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// ---------- Catálogo: pode ser apagado e recarregado a qualquer momento ----------

@Entity(tableName = "items", indices = [Index("kind", "sort"), Index("nameKey")])
data class ItemEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val name: String,
    /** Nome normalizado (sem acento/caixa) para busca. */
    val nameKey: String,
    val categoryId: String,
    /** Todas as categorias, separadas por \u001F. */
    val categories: String,
    val logo: String?,
    val quality: String?,
    val tags: String,
    val channelNumber: Int?,
    /** Cabeçalhos "chave\u001Fvalor" separados por \u001E. */
    val headers: String,
    val streamUrl: String?,
    val fallbackUrl: String?,
    val epgChannelId: String?,
    /** Id do canal no EPG depois do casamento (EpgMatcher). */
    val epgKey: String?,
    val remoteId: Long?,
    val rating: String?,
    val plot: String?,
    val year: Int?,
    val seriesTitle: String?,
    val season: Int?,
    val episode: Int?,
    val poster: String?,
    val backdrop: String?,
    /** Ordem original da lista. */
    val sort: Int,
)

/** Liga item ↔ categoria (um canal pode estar em várias). */
@Entity(tableName = "item_categories", primaryKeys = ["category", "itemId"], indices = [Index("kind", "category", "sort")])
data class ItemCategoryEntity(val kind: String, val category: String, val itemId: String, val sort: Int)

@Entity(tableName = "categories", primaryKeys = ["kind", "id"])
data class CategoryEntity(val kind: String, val id: String, val name: String, val count: Int, val sort: Int)

@Entity(tableName = "programmes", indices = [Index("channelKey", "startMs"), Index("endMs")])
data class ProgrammeEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val channelKey: String,
    val startMs: Long,
    val endMs: Long,
    val title: String,
    val description: String,
)

// ---------- Usuário: nunca apagado por uma recarga da lista ----------

@Entity(tableName = "favorites")
data class FavoriteEntity(@PrimaryKey val itemId: String, val addedAt: Long)

@Entity(tableName = "progress")
data class ProgressEntity(@PrimaryKey val itemId: String, val positionMs: Long, val durationMs: Long, val updatedAt: Long)

/** Pares chave/valor do estado de sincronização (última carga, contagens…). */
@Entity(tableName = "meta")
data class MetaEntity(@PrimaryKey val key: String, val value: String)
