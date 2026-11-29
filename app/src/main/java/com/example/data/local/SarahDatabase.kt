package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        MemoryChunkEntity::class,
        SkillNodeEntity::class,
        SkillEvolutionEntity::class,
        TerminalHistoryEntity::class,
        AuditLogEntity::class,
        IncidentAlertEntity::class,
        LearningNoticeEntity::class,
        NeuralWeightMatrixEntity::class,
        NeuralActivationStateEntity::class,
        HebbianMemoryNodeEntity::class,
        EntangleEntity::class,
        ControllerProfileEntity::class,
        CommandShortcutEntity::class
    ],
    version = 6,
    exportSchema = false
)
abstract class SarahDatabase : RoomDatabase() {
    abstract fun memoryDao(): MemoryDao
    abstract fun skillDao(): SkillDao
    abstract fun terminalDao(): TerminalDao
    abstract fun opsDao(): OpsDao
    abstract fun neuralStateDao(): NeuralStateDao
    abstract fun entangleDao(): EntangleDao
    abstract fun controllerProfileDao(): ControllerProfileDao
    abstract fun commandShortcutDao(): CommandShortcutDao

    companion object {
        @Volatile
        private var INSTANCE: SarahDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `neural_weight_matrices` (
                        `matrixId` TEXT NOT NULL,
                        `modelVersion` TEXT NOT NULL,
                        `rows` INTEGER NOT NULL,
                        `cols` INTEGER NOT NULL,
                        `formatVersion` INTEGER NOT NULL,
                        `weightBlob` BLOB NOT NULL,
                        `biasOrTraceBlob` BLOB NOT NULL,
                        `frobeniusNorm` REAL NOT NULL,
                        `epochsTrained` INTEGER NOT NULL,
                        `totalUpdates` INTEGER NOT NULL,
                        `lastLoss` REAL NOT NULL,
                        `accuracy` REAL NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`matrixId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `neural_activation_states` (
                        `stateKey` TEXT NOT NULL,
                        `lastQuery` TEXT NOT NULL,
                        `activeExpertIndex` INTEGER NOT NULL,
                        `activeExpertLabel` TEXT NOT NULL,
                        `confidence` REAL NOT NULL,
                        `hiddenReLuCsv` TEXT NOT NULL,
                        `hebbianConceptCsv` TEXT NOT NULL,
                        `expertProbsCsv` TEXT NOT NULL,
                        `eligibilityTraceCsv` TEXT NOT NULL,
                        `synapticEnergy` REAL NOT NULL,
                        `epochsTrained` INTEGER NOT NULL,
                        `hebbianSteps` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`stateKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `hebbian_memory_nodes` (
                        `nodeId` TEXT NOT NULL,
                        `conceptLabel` TEXT NOT NULL,
                        `domain` TEXT NOT NULL,
                        `source` TEXT NOT NULL,
                        `vector64Csv` TEXT NOT NULL,
                        `activationEnergy` REAL NOT NULL,
                        `synapticWeight` REAL NOT NULL,
                        `firingCount` INTEGER NOT NULL,
                        `cumulativeReward` REAL NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        `lastFiredAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`nodeId`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `neural_weight_matrices` ADD COLUMN `revision` INTEGER NOT NULL DEFAULT 1"
                )
                db.execSQL(
                    "ALTER TABLE `neural_weight_matrices` ADD COLUMN `checksumCrc32` INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE `neural_weight_matrices` ADD COLUMN `syncedToCloud` INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE `hebbian_memory_nodes` ADD COLUMN `syncedToCloud` INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `hebbian_memory_nodes` ADD COLUMN `qubitAlpha` REAL NOT NULL DEFAULT 0.7071067811865476"
                )
                db.execSQL(
                    "ALTER TABLE `hebbian_memory_nodes` ADD COLUMN `qubitBeta` REAL NOT NULL DEFAULT 0.7071067811865476"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `entangled_nodes` (
                        `id` TEXT NOT NULL,
                        `nodeAId` TEXT NOT NULL,
                        `nodeBId` TEXT NOT NULL,
                        `correlationCoeff` REAL NOT NULL,
                        `contextLabelA` TEXT NOT NULL,
                        `contextLabelB` TEXT NOT NULL,
                        `lastCollapsedAtMs` INTEGER NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `controller_profiles` (
                        `id` TEXT NOT NULL,
                        `userId` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `cursorSensitivity` REAL NOT NULL DEFAULT 1.35,
                        `touchpadSensitivity` REAL NOT NULL DEFAULT 1.45,
                        `deadzone` REAL NOT NULL DEFAULT 0.08,
                        `predictionHorizonMs` REAL NOT NULL DEFAULT 14.0,
                        `smoothingFactor` REAL NOT NULL DEFAULT 0.28,
                        `hapticPreset` TEXT NOT NULL DEFAULT 'PRECISION_MICRO',
                        `pollingCapHz` INTEGER NOT NULL DEFAULT 125,
                        `mappingsJson` TEXT NOT NULL DEFAULT '{}',
                        `isActive` INTEGER NOT NULL DEFAULT 0,
                        `syncedToCloud` INTEGER NOT NULL DEFAULT 0,
                        `updatedAtMs` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `command_shortcuts` (
                        `id` TEXT NOT NULL,
                        `userId` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `triggerPhrase` TEXT NOT NULL,
                        `aliasesCsv` TEXT NOT NULL DEFAULT '',
                        `category` TEXT NOT NULL DEFAULT 'ASSISTIVE_VOICE',
                        `description` TEXT NOT NULL DEFAULT '',
                        `stepsJson` TEXT NOT NULL DEFAULT '[]',
                        `isEnabled` INTEGER NOT NULL DEFAULT 1,
                        `runCount` INTEGER NOT NULL DEFAULT 0,
                        `lastRunAtMs` INTEGER NOT NULL DEFAULT 0,
                        `syncedToCloud` INTEGER NOT NULL DEFAULT 0,
                        `updatedAtMs` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): SarahDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SarahDatabase::class.java,
                    "sarah_offline_brain.db"
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6
                    )
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

