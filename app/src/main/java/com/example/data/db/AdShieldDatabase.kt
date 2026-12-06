package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import com.example.data.model.BlocklistSourceCategory
import com.example.data.model.DomainCategory
import com.example.data.model.FilterAction
import com.example.data.model.FilterLayer

class EnumConverters {
    @TypeConverter fun fromSourceCategory(v: BlocklistSourceCategory): String = v.name
    @TypeConverter fun toSourceCategory(v: String): BlocklistSourceCategory =
        runCatching { BlocklistSourceCategory.valueOf(v) }.getOrDefault(BlocklistSourceCategory.ADVERTISEMENT)

    @TypeConverter fun fromDomainCategory(v: DomainCategory): String = v.name
    @TypeConverter fun toDomainCategory(v: String): DomainCategory =
        runCatching { DomainCategory.valueOf(v) }.getOrDefault(DomainCategory.UNKNOWN)

    @TypeConverter fun fromFilterAction(v: FilterAction): String = v.name
    @TypeConverter fun toFilterAction(v: String): FilterAction =
        runCatching { FilterAction.valueOf(v) }.getOrDefault(FilterAction.ALLOWED)

    @TypeConverter fun fromFilterLayer(v: FilterLayer): String = v.name
    @TypeConverter fun toFilterLayer(v: String): FilterLayer =
        runCatching { FilterLayer.valueOf(v) }.getOrDefault(FilterLayer.DNS)
}

@Database(
    entities = [
        BlocklistSourceEntity::class,
        CustomRuleEntity::class,
        ProtectionLogEntity::class,
        AppTrafficStatEntity::class,
        DailyStatEntity::class
    ],
    version = 1,
    exportSchema = false
)
@TypeConverters(EnumConverters::class)
abstract class AdShieldDatabase : RoomDatabase() {
    abstract fun blocklistSourceDao(): BlocklistSourceDao
    abstract fun customRuleDao(): CustomRuleDao
    abstract fun protectionLogDao(): ProtectionLogDao
    abstract fun statsDao(): StatsDao

    companion object {
        @Volatile
        private var INSTANCE: AdShieldDatabase? = null

        fun getInstance(context: Context): AdShieldDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AdShieldDatabase::class.java,
                    "adshield_db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
