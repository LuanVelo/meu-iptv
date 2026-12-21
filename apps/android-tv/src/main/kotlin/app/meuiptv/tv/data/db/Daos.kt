package app.meuiptv.tv.data.db

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface CatalogDao {
    @Query("DELETE FROM items") suspend fun clearItems()
    /** Xtream: episódios já abertos (x:e:) não vêm na lista; ficam para "Continuar assistindo". */
    @Query("DELETE FROM items WHERE id NOT LIKE 'x:e:%'") suspend fun clearItemsKeepEpisodes()
    @Query("DELETE FROM item_categories") suspend fun clearLinks()
    @Query("DELETE FROM categories") suspend fun clearCategories()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertItems(items: List<ItemEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertLinks(links: List<ItemCategoryEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertCategories(cats: List<CategoryEntity>)

    /** Troca o catálogo inteiro de uma vez: quem está lendo nunca vê uma lista pela metade. */
    @Transaction
    suspend fun replaceCatalog(items: List<ItemEntity>, links: List<ItemCategoryEntity>, cats: List<CategoryEntity>, keepEpisodes: Boolean = false) {
        if (keepEpisodes) clearItemsKeepEpisodes() else clearItems()
        clearLinks(); clearCategories()
        items.chunked(500).forEach { insertItems(it) }
        links.chunked(500).forEach { insertLinks(it) }
        insertCategories(cats)
    }

    @Query("UPDATE items SET epgKey = :epgKey WHERE id = :id") suspend fun setEpgKey(id: String, epgKey: String?)

    @Transaction
    suspend fun setEpgKeys(keys: Map<String, String?>) { keys.forEach { (id, k) -> setEpgKey(id, k) } }

    @Query("SELECT * FROM categories WHERE kind = :kind ORDER BY sort")
    fun categories(kind: String): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM items WHERE kind = :kind ORDER BY sort")
    fun pageAll(kind: String): PagingSource<Int, ItemEntity>

    @Query("SELECT i.* FROM item_categories c JOIN items i ON i.id = c.itemId WHERE c.kind = :kind AND c.category = :category ORDER BY c.sort")
    fun pageByCategory(kind: String, category: String): PagingSource<Int, ItemEntity>

    @Query("SELECT i.* FROM favorites f JOIN items i ON i.id = f.itemId WHERE i.kind = :kind ORDER BY f.addedAt DESC")
    fun pageFavorites(kind: String): PagingSource<Int, ItemEntity>

    /** Busca sem acento: substring em qualquer parte do nome. */
    @Query("SELECT * FROM items WHERE nameKey LIKE '%' || :q || '%' ORDER BY kind, sort")
    fun pageSearch(q: String): PagingSource<Int, ItemEntity>

    /**
     * Busca de um tipo, sem acento (nameKey). Ordem: nome que começa com o termo, palavra que começa com ele, o resto.
     * Episódios do Xtream (x:e:) ficam de fora: a série aparece uma vez só.
     */
    @Query(
        """SELECT * FROM items
           WHERE kind = :kind AND id NOT LIKE 'x:e:%' AND nameKey LIKE '%' || :q || '%' ESCAPE '\'
           ORDER BY CASE WHEN nameKey LIKE :q || '%' ESCAPE '\' THEN 0
                         WHEN nameKey LIKE '% ' || :q || '%' ESCAPE '\' THEN 1 ELSE 2 END, sort
           LIMIT :limit"""
    )
    suspend fun searchKind(kind: String, q: String, limit: Int): List<ItemEntity>

    // Ids na ordem da tela, para CH+/CH− no player.
    @Query("SELECT id FROM items WHERE kind = :kind ORDER BY sort") suspend fun idsAll(kind: String): List<String>
    @Query("SELECT itemId FROM item_categories WHERE kind = :kind AND category = :category ORDER BY sort")
    suspend fun idsByCategory(kind: String, category: String): List<String>
    @Query("SELECT f.itemId FROM favorites f JOIN items i ON i.id = f.itemId WHERE i.kind = :kind ORDER BY f.addedAt DESC")
    suspend fun idsFavorites(kind: String): List<String>

    // ---------- Filmes e séries (prateleiras) ----------

    /** Uma prateleira de filmes: os primeiros da categoria, na ordem da lista. */
    @Query("SELECT i.* FROM item_categories c JOIN items i ON i.id = c.itemId WHERE c.kind = 'MOVIE' AND c.category = :category ORDER BY c.sort LIMIT :limit")
    suspend fun moviesIn(category: String, limit: Int): List<ItemEntity>

    /**
     * Uma prateleira de séries: o M3U traz cada episódio como um item. Aqui sai um por série
     * (o primeiro episódio da lista), que representa a série na tela.
     */
    @Query(
        """SELECT * FROM items WHERE id IN (
             SELECT id FROM (SELECT i.id AS id, MIN(c.sort) FROM item_categories c JOIN items i ON i.id = c.itemId
                             WHERE c.kind = 'SERIES' AND c.category = :category
                             GROUP BY COALESCE(i.seriesTitle, i.name)))
           ORDER BY sort LIMIT :limit"""
    )
    suspend fun seriesIn(category: String, limit: Int): List<ItemEntity>

    /** Episódios de uma série, por temporada e número. */
    @Query("SELECT * FROM items WHERE kind = 'SERIES' AND COALESCE(seriesTitle, name) = :series AND streamUrl IS NOT NULL ORDER BY season, episode, sort")
    suspend fun episodes(series: String): List<ItemEntity>

    /** Xtream: o item da série (sem stream), que traz pôster, fundo e sinopse. */
    @Query("SELECT * FROM items WHERE kind = 'SERIES' AND id LIKE 'x:s:%' AND seriesTitle = :series LIMIT 1")
    suspend fun seriesContainer(series: String): ItemEntity?

    /** "Continuar assistindo": começou (mais de 30 s) e não terminou (menos de 95 %). */
    @Query(
        """SELECT i.* FROM progress p JOIN items i ON i.id = p.itemId
           WHERE i.kind = :kind AND p.positionMs > 30000 AND (p.durationMs <= 0 OR p.positionMs < p.durationMs * 0.95)
           ORDER BY p.updatedAt DESC LIMIT 30"""
    )
    fun inProgress(kind: String): Flow<List<ItemEntity>>

    @Query("SELECT i.* FROM favorites f JOIN items i ON i.id = f.itemId WHERE i.kind = :kind ORDER BY f.addedAt DESC LIMIT 60")
    fun favorites(kind: String): Flow<List<ItemEntity>>

    // ---------- Início ----------

    /** "Continuar assistindo" de filmes e séries juntos, do mais recente. */
    @Query(
        """SELECT i.* FROM progress p JOIN items i ON i.id = p.itemId
           WHERE i.kind IN ('MOVIE', 'SERIES') AND p.positionMs > 30000 AND (p.durationMs <= 0 OR p.positionMs < p.durationMs * 0.95)
           ORDER BY p.updatedAt DESC LIMIT 30"""
    )
    fun inProgressVod(): Flow<List<ItemEntity>>

    /** Minha lista de filmes e séries juntos. */
    @Query("SELECT i.* FROM favorites f JOIN items i ON i.id = f.itemId WHERE i.kind IN ('MOVIE', 'SERIES') ORDER BY f.addedAt DESC LIMIT 60")
    fun favoritesVod(): Flow<List<ItemEntity>>

    /** Os primeiros itens de um tipo, na ordem da lista. */
    @Query("SELECT * FROM items WHERE kind = :kind ORDER BY sort LIMIT :limit")
    fun firstOf(kind: String, limit: Int): Flow<List<ItemEntity>>

    /** As primeiras séries (uma por série, representada pelo 1º episódio). */
    @Query(
        """SELECT * FROM items WHERE id IN (
             SELECT id FROM (SELECT id, MIN(sort) FROM items WHERE kind = 'SERIES' GROUP BY COALESCE(seriesTitle, name)))
           ORDER BY sort LIMIT :limit"""
    )
    fun firstSeries(limit: Int): Flow<List<ItemEntity>>

    @Query("SELECT * FROM items WHERE id = :id") suspend fun item(id: String): ItemEntity?

    @Query("SELECT * FROM items WHERE kind = 'LIVE'") suspend fun liveItems(): List<ItemEntity>

    @Query("SELECT COUNT(*) FROM items") suspend fun count(): Int
}

@Dao
interface EpgDao {
    @Query("DELETE FROM programmes") suspend fun clear()
    @Insert suspend fun insert(list: List<ProgrammeEntity>)

    @Transaction
    suspend fun replace(list: List<ProgrammeEntity>) {
        clear()
        list.chunked(500).forEach { insert(it) }
    }

    /** O que está passando agora em todos os canais (poucos milhares de linhas no máximo). */
    @Query("SELECT * FROM programmes WHERE startMs <= :now AND endMs > :now")
    fun nowPlaying(now: Long): Flow<List<ProgrammeEntity>>

    @Query("SELECT * FROM programmes WHERE channelKey = :channelKey AND endMs > :now ORDER BY startMs LIMIT :limit")
    suspend fun upcoming(channelKey: String, now: Long, limit: Int): List<ProgrammeEntity>

    @Query("DELETE FROM programmes WHERE endMs < :before") suspend fun prune(before: Long)
}

@Dao
interface UserDao {
    @Query("SELECT itemId FROM favorites") fun favoriteIds(): Flow<List<String>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun addFavorite(f: FavoriteEntity)
    @Query("DELETE FROM favorites WHERE itemId = :itemId") suspend fun removeFavorite(itemId: String)
    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE itemId = :itemId)") suspend fun isFavorite(itemId: String): Boolean

    @Upsert suspend fun saveProgress(p: ProgressEntity)
    @Query("SELECT * FROM progress WHERE itemId = :itemId") suspend fun progress(itemId: String): ProgressEntity?
    @Query("SELECT * FROM progress") fun allProgress(): Flow<List<ProgressEntity>>

    @Upsert suspend fun putMeta(m: MetaEntity)
    @Query("SELECT value FROM meta WHERE `key` = :key") suspend fun meta(key: String): String?
}
