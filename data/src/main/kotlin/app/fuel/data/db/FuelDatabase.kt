package app.fuel.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteDatabase
import app.fuel.data.db.dao.BackupDao
import app.fuel.data.db.dao.PlanTemplateDao
import app.fuel.data.db.dao.ProductDao
import app.fuel.data.db.dao.SessionDao
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.db.entity.PlanTemplateEntity
import app.fuel.data.db.entity.PlanTemplateItemEntity
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.db.entity.SessionItemEntity
import app.fuel.data.db.entity.SessionSegmentEntity

/**
 * Base Room de l'appli (ADR 002, architecture §5.2).
 *
 * Schéma exporté dans `data/schemas/` (versionné) : toute évolution incrémente `version`, ajoute une migration
 * (`AutoMigration` ou `Migration`) et son test (`MigrationTestHelper`) ; jamais de migration destructive.
 */
@Database(
    entities = [
        ProductEntity::class,
        PlanTemplateEntity::class,
        PlanTemplateItemEntity::class,
        SessionEntity::class,
        SessionItemEntity::class,
        ScheduledIntakeEntity::class,
        FeedbackEntity::class,
        SessionSegmentEntity::class
    ],
    // v2 (ticket 012) : colonne `product.fructoseRatio` (nullable), migration automatique sans perte.
    // v3 (ticket 014, BUG-027) : colonne `session.intakeIntervalMin` (nullable), migration automatique sans perte.
    // v4 (ticket 028) : colonne `session.hydrationRhythmMin` (nullable), migration automatique sans perte.
    // v5 (ticket 032) : colonnes `product.icon` et `product.accent` (nullables), migration automatique sans perte.
    // v6 (ticket 015) : colonne `session.sipRemindersEnabled` (nullable), migration automatique sans perte.
    // v7 (ticket 034) : ressenti à 3 échelles (`feedback.effort`, `form`, `digestion`) ; `energy` renommée `form`,
    // `digestiveComfort` renommée `digestiveComfortLegacy` (lecture seule), migration automatique sans perte.
    // v8 (ticket 049) : colonnes `product.stock`, `product.stockAlertThreshold` et `scheduled_intake.portionsJson`
    // (nullables), migration automatique sans perte.
    // v9 (ticket 084-d) : colonnes `session.waterVenue`, `waterTempC`, `wetsuit` et `feedSupport` (nullables, natation),
    // migration automatique sans perte.
    // v10 (ticket 085-b, ADR 014) : table `session_segment` (séance multisport), colonne `session.format`
    // (`NOT NULL DEFAULT 'SINGLE'`), colonnes `session_item.segmentPosition` et `scheduled_intake.segmentPosition`
    // (nullables), migration automatique sans recopie.
    // v11 (ticket 085-d3) : colonnes `session_segment.intakeIntervalMin` et `hydrationRhythmMin` (nullables, horaires
    // d'un triathlon par segment), migration automatique sans perte ; le schéma 10 exporté n'est pas modifié.
    version = FuelDatabase.SCHEMA_VERSION,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7, spec = FeedbackScalesMigration::class),
        AutoMigration(from = 7, to = 8),
        AutoMigration(from = 8, to = 9),
        AutoMigration(from = 9, to = 10),
        AutoMigration(from = 10, to = 11)
    ]
)
@TypeConverters(Converters::class)
abstract class FuelDatabase : RoomDatabase() {
    abstract fun productDao(): ProductDao

    abstract fun planTemplateDao(): PlanTemplateDao

    abstract fun sessionDao(): SessionDao

    /** Export / import et suppression de toutes les données (ticket 017) ; aucun changement de schéma. */
    abstract fun backupDao(): BackupDao

    companion object {
        /** Fichier de la base (`databases/fuel.db`), inclus dans la sauvegarde Android (R10). */
        const val NAME: String = "fuel.db"

        /** Version du schéma (`@Database.version`), écrite aussi dans les fichiers d'export (ticket 017). */
        const val SCHEMA_VERSION: Int = 11

        /** Base de l'appli ; à créer **une seule fois** par processus (conteneur `DataModule`). */
        fun create(context: Context): FuelDatabase =
            Room.databaseBuilder(context.applicationContext, FuelDatabase::class.java, NAME)
                .addCallback(seedCallback(context.applicationContext))
                .build()

        /**
         * Pré-remplissage des produits génériques à la création de la base (RAV-1 CA2). `internal` : visible des
         * `testFixtures` du module (`createInMemory`, ticket 089), qui pré-remplissent exactement de la même façon, mais
         * pas des autres modules.
         */
        internal fun seedCallback(context: Context): Callback = object : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                BuiltInProducts.insertInto(db, BuiltInProducts.all(context))
            }
        }
    }
}
