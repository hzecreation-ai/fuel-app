package app.fuel.data.db

import android.content.Context
import androidx.room.Room

/**
 * Base en mémoire pour les tests, avec les mêmes produits pré-remplis que la vraie base. Fournie par les `testFixtures`
 * du module `:data` (ticket 089) : elle n'est plus compilée dans l'appli.
 */
fun FuelDatabase.Companion.createInMemory(context: Context): FuelDatabase =
    Room.inMemoryDatabaseBuilder(context.applicationContext, FuelDatabase::class.java)
        .addCallback(FuelDatabase.seedCallback(context.applicationContext))
        .build()
