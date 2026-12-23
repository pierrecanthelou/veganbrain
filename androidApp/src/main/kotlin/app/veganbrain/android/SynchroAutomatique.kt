package app.veganbrain.android

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * SYN-11 : appelle `revenu` à chaque fois qu'un réseau devient celui de l'app, y compris au lancement
 * (https://developer.android.com/develop/connectivity/network-ops/reading-network-state).
 */
internal fun Context.suivreLeReseau(revenu: () -> Unit) {
    getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(
        object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = revenu()
        },
    )
}

/** SYN-11 : 15 minutes, le plus court que WorkManager permette. Le moment reste au choix du système. */
internal fun Context.programmerLaSynchro() {
    val demande = PeriodicWorkRequestBuilder<TacheSynchro>(15, TimeUnit.MINUTES)
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        .build()
    WorkManager.getInstance(this).enqueueUniquePeriodicWork("synchro", ExistingPeriodicWorkPolicy.KEEP, demande)
}

/** Toujours « réussie » : un échec se rejoue au passage suivant, et l'app suit ses propres délais (ERR-04). */
internal class TacheSynchro(contexte: Context, parametres: WorkerParameters) : CoroutineWorker(contexte, parametres) {
    override suspend fun doWork(): Result {
        (applicationContext as VeganBrainApp).declencheurs().tachePeriodique()
        return Result.success()
    }
}
