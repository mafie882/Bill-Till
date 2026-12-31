package com.billtill.app.data.dao

import androidx.room.*
import com.billtill.app.data.entity.Offer
import kotlinx.coroutines.flow.Flow

@Dao
interface OfferDao {
    @Query("SELECT * FROM offers ORDER BY endAt DESC, id DESC")
    fun observeAll(): Flow<List<Offer>>

    @Query("SELECT * FROM offers")
    suspend fun getAll(): List<Offer>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(offer: Offer): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(offers: List<Offer>)

    @Delete
    suspend fun delete(offer: Offer)
}
