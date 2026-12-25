package com.example.larkspur

import android.app.Application
import android.content.Context
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.signetsentry.SignetClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Everything the screens show. */
data class Ui(
    val store: Storefront? = null,
    val customer: String? = null,
    /** A sign-in that waits for the code the shop sent. */
    val codeFor: String? = null,
    val bag: Map<String, Int> = emptyMap(),
    val order: Order? = null,
    val busy: Boolean = false,
    val message: String? = null,
)

class ShopModel(app: Application) : AndroidViewModel(app) {
    /** Private to this app and left out of backups (allowBackup in the manifest). */
    private val saved = app.getSharedPreferences("larkspur", Context.MODE_PRIVATE)

    /** Where the shop's server is. An emulator finds your computer at 10.0.2.2. */
    var address: String = saved.getString("address", null) ?: "http://10.0.2.2:8787"
        private set

    private var shop = Shop(address)

    /** One client for the whole app. It needs the public site key, which this shop's server hands out; yours can be built in. */
    private var signet: SignetClient? = null

    var ui by mutableStateOf(Ui())
        private set

    init {
        open(address)
    }

    /** Opens the shop at [at], as the customer who was signed in there. */
    fun open(at: String) = work {
        val typed = at.trim().trimEnd('/')
        address = if ("://" in typed) typed else "http://$typed"
        shop = Shop(address).apply { token = saved.getString("token", null) }
        ui = Ui(busy = true)
        val store = shop.open()
        saved.edit().putString("address", address).apply()
        signet = SignetClient(siteKey = store.siteKey, appId = getApplication<Application>().packageName, baseUrl = store.signetUrl, timeoutMs = 3_000)
        ui = ui.copy(store = store)
        // A phone may close an app while its ID check is open. The server still knows the order, so pick it up from there.
        if (shop.token == null) return@work
        try {
            val (customer, order) = shop.me()
            ui = ui.copy(customer = customer, order = order)
        } catch (e: ShopException) {
            if (e.status == 401) signOut() else throw e   // the server has forgotten this sign-in, so the shop starts over
        }
    }

    /**
     * What Signet is told about this phone, as a session ID for the shop's server. Null when it does not come within three seconds: the
     * shop goes on without it, because a customer never waits for a fraud check and is never turned away for want of one.
     */
    private suspend fun session(): String? = withContext(Dispatchers.IO) { runCatching { signet?.collect(getApplication()) }.getOrNull() }

    fun signUp(firstName: String, lastName: String, email: String, password: String) = work {
        welcome(shop.signUp(firstName, lastName, email, password, session()))
    }

    fun logIn(email: String, password: String) = work {
        val signIn = shop.logIn(email, password, session())
        if (signIn.customer == null) ui = ui.copy(codeFor = signIn.codeFor) else welcome(signIn.customer)
    }

    fun enterCode(code: String) = work { ui.codeFor?.let { welcome(shop.enterCode(it, code, phone = Build.MODEL)) } }

    private fun welcome(customer: String) {
        saved.edit().putString("token", shop.token).apply()
        ui = ui.copy(customer = customer, codeFor = null)
    }

    fun signOut() {
        shop.token = null
        saved.edit().remove("token").apply()
        ui = Ui(store = ui.store)
    }

    /** Another one of [product], or one less. */
    fun put(product: Product, more: Int) {
        val quantity = ((ui.bag[product.id] ?: 0) + more).coerceIn(0, 20)
        ui = ui.copy(bag = if (quantity == 0) ui.bag - product.id else ui.bag + (product.id to quantity))
    }

    fun placeOrder() = work {
        val order = shop.placeOrder(ui.bag, session())
        ui = ui.copy(order = order, bag = emptyMap())
    }

    /** Asks the shop's server for an ID check of the open order, and lets [show] put its page on the screen. */
    fun startIdCheck(show: (IdCheck) -> Unit) = work { ui.order?.let { show(shop.startIdCheck(it.id)) } }

    /** The page closed. How the check ended is not the phone's to say: ask the shop's server, which asks Signet. */
    fun idCheckClosed(problem: String? = null) = work {
        for (wait in 0..20) {
            val order = shop.readOrder((ui.order ?: return@work).id)
            ui = ui.copy(order = order, message = problem)
            if (order.status != Order.Status.CHECKING) break
            delay(2_000)
        }
    }

    fun closeOrder() {
        ui = ui.copy(order = null, message = null)
    }

    /** Does one thing while the buttons wait, and shows what went wrong. */
    private fun work(block: suspend () -> Unit) {
        viewModelScope.launch {
            ui = ui.copy(busy = true, message = null)
            try {
                block()
            } catch (e: ShopException) {
                if (e.status == 401 && shop.token != null) signOut()   // the server has forgotten this sign-in
                ui = ui.copy(message = e.message)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {   // no answer, or one that is not the shop's
                ui = ui.copy(message = "The shop's server did not answer at $address.")
            }
            ui = ui.copy(busy = false)
        }
    }
}
