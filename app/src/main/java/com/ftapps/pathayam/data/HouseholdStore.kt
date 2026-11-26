package com.ftapps.pathayam.data

import com.ftapps.pathayam.data.model.Appliance
import com.ftapps.pathayam.data.model.Category
import com.ftapps.pathayam.data.model.Dish
import com.ftapps.pathayam.data.model.Item
import com.ftapps.pathayam.data.model.Loan
import com.ftapps.pathayam.data.model.Refill
import com.ftapps.pathayam.data.model.Shop
import com.ftapps.pathayam.data.model.Template
import com.ftapps.pathayam.log.AppLog
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@OptIn(ExperimentalCoroutinesApi::class)
class HouseholdStore(session: SessionManager, private val scope: CoroutineScope) {

    val hid: StateFlow<String?> = session.state
        .map { (it as? SessionState.Ready)?.hid }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, null)

    private fun snapshots(query: (String) -> Query): StateFlow<QuerySnapshot?> = hid
        .flatMapLatest { current ->
            if (current == null) {
                flowOf(null)
            } else {
                query(current).snapshotsFlow()
                    .map<QuerySnapshot, QuerySnapshot?> { it }
                    .retryWhen { error, attempt ->
                        AppLog.w(TAG, "Listener failed, retrying", error)
                        delay(minOf(RETRY_MAX_MS, RETRY_BASE_MS * (attempt + 1)))
                        true
                    }
            }
        }
        .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    private fun <T> listOf(source: StateFlow<QuerySnapshot?>, mapper: (DocumentSnapshot) -> T): StateFlow<List<T>> =
        source.map { snap -> snap?.documents?.map(mapper).orEmpty() }
            .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), emptyList())

    private val itemSnap = snapshots { Fs.items(it) }
    private val categorySnap = snapshots { Fs.categories(it) }
    private val shopSnap = snapshots { Fs.shops(it) }
    private val templateSnap = snapshots { Fs.templates(it) }
    private val dishSnap = snapshots { Fs.dishes(it) }
    private val refillSnap = snapshots { Fs.refills(it) }
    private val applianceSnap = snapshots { Fs.appliances(it) }
    private val loanSnap = snapshots { Fs.loans(it) }

    val allItems: StateFlow<List<Item>> = listOf(itemSnap, Item::from)

    val items: StateFlow<List<Item>> = allItems
        .map { list -> list.filter { !it.isDeleted } }
        .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), emptyList())

    val binItems: StateFlow<List<Item>> = allItems
        .map { list -> list.filter { it.isDeleted && it.mergedInto == null }.sortedByDescending { it.deletedAt } }
        .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), emptyList())

    val categories: StateFlow<List<Category>> = categorySnap
        .map { snap -> snap?.documents?.map(Category::from).orEmpty().sortedWith(compareBy({ it.id == Category.OTHER_ID }, { it.sortOrder }, { it.name })) }
        .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), emptyList())

    val shops: StateFlow<List<Shop>> = shopSnap
        .map { snap -> snap?.documents?.map(Shop::from).orEmpty().sortedBy { it.name.lowercase() } }
        .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), emptyList())

    val templates: StateFlow<List<Template>> = listOf(templateSnap, Template::from)
    val dishes: StateFlow<List<Dish>> = listOf(dishSnap, Dish::from)
    val refills: StateFlow<List<Refill>> = listOf(refillSnap, Refill::from)
    val appliances: StateFlow<List<Appliance>> = listOf(applianceSnap, Appliance::from)
    val loans: StateFlow<List<Loan>> = listOf(loanSnap, Loan::from)

    val hasPendingWrites: StateFlow<Boolean> = combine(
        listOf<Flow<QuerySnapshot?>>(itemSnap, categorySnap, shopSnap, templateSnap, dishSnap, refillSnap, applianceSnap, loanSnap),
    ) { snaps -> snaps.any { it?.metadata?.hasPendingWrites() == true } }
        .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), false)

    val isOfflineCache: StateFlow<Boolean> = itemSnap
        .map { it?.metadata?.isFromCache == true }
        .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), false)

    private companion object {
        const val TAG = "HouseholdStore"
        const val STOP_TIMEOUT = 15_000L
        const val RETRY_BASE_MS = 2_000L
        const val RETRY_MAX_MS = 30_000L
    }
}
