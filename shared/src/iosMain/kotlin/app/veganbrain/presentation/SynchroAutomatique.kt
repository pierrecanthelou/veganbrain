package app.veganbrain.presentation

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import platform.BackgroundTasks.BGAppRefreshTaskRequest
import platform.BackgroundTasks.BGTaskScheduler
import platform.Foundation.NSDate
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.Network.nw_path_get_status
import platform.Network.nw_path_monitor_create
import platform.Network.nw_path_monitor_set_queue
import platform.Network.nw_path_monitor_set_update_handler
import platform.Network.nw_path_monitor_start
import platform.Network.nw_path_monitor_t
import platform.Network.nw_path_status_satisfied
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.darwin.dispatch_get_main_queue

// Déclaré aussi dans iosApp/Info.plist (BGTaskSchedulerPermittedIdentifiers).
private const val TACHE = "app.veganbrain.ios.synchro"

private var moniteur: nw_path_monitor_t = null

/**
 * SYN-11 sur iOS : premier plan, retour du réseau, et `BGAppRefreshTask`, que le système lance quand il le décide.
 * À appeler avant la fin du lancement de l'app : BGTaskScheduler l'exige pour l'enregistrement
 * (https://developer.apple.com/documentation/backgroundtasks/bgtaskscheduler/register(fortaskwithidentifier:using:launchhandler:)).
 */
@OptIn(ExperimentalForeignApi::class)
internal fun lancerLaSynchroSeule(declencheurs: Declencheurs, portee: CoroutineScope) {
    val avis = NSNotificationCenter.defaultCenter
    val filPrincipal = NSOperationQueue.mainQueue
    avis.addObserverForName(UIApplicationDidBecomeActiveNotification, null, filPrincipal) { declencheurs.premierPlan() }
    avis.addObserverForName(UIApplicationDidEnterBackgroundNotification, null, filPrincipal) { programmer() }

    moniteur = nw_path_monitor_create().also {
        nw_path_monitor_set_queue(it, dispatch_get_main_queue())
        nw_path_monitor_set_update_handler(it) { chemin ->
            if (nw_path_get_status(chemin) == nw_path_status_satisfied) declencheurs.reseauRevenu()
        }
        nw_path_monitor_start(it)
    }

    BGTaskScheduler.sharedScheduler.registerForTaskWithIdentifier(TACHE, dispatch_get_main_queue()) { tache ->
        programmer()
        val essai = portee.launch { declencheurs.tachePeriodique() }
        tache?.expirationHandler = { essai.cancel() }
        essai.invokeOnCompletion { echec -> tache?.setTaskCompletedWithSuccess(echec == null) }
    }
}

/** Une demande ne vaut que pour un lancement : elle est refaite à chaque passage en arrière-plan et à chaque tâche. */
@OptIn(ExperimentalForeignApi::class)
private fun programmer() {
    val demande = BGAppRefreshTaskRequest(TACHE)
    demande.earliestBeginDate = NSDate.dateWithTimeIntervalSinceNow(15 * 60.0)
    BGTaskScheduler.sharedScheduler.submitTaskRequest(demande, null)
}
