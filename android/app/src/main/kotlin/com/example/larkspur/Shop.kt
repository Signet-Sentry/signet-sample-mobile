package com.example.larkspur

import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class Product(val id: String, val name: String, val price: Int, val minAge: Int?)

/** What the shop sells, and what the Signet SDK needs: the site key, which is public. */
class Storefront(val products: List<Product>, val test: Boolean, val siteKey: String, val signetUrl: String)

data class Order(val id: String, val status: Status, val total: Int, val minAge: Int) {
    enum class Status { PLACED, NEEDS_ID, CHECKING, HELD, DECLINED }
}

/** How a sign-in went: straight in as [customer], or [codeFor] is the sign-in that waits for the code the shop sent. */
class SignIn(val customer: String?, val codeFor: String?)

class IdCheck(val url: String, val callbackScheme: String)

/** The shop's server said no. [message] is written for the customer. */
class ShopException(val status: Int, message: String) : Exception(message)

/**
 * The shop's own server. It holds the secret key and makes every decision, so this app has nothing worth stealing: it sends what the
 * customer does, with the session ID of the phone, and shows what the server answers.
 */
class Shop(private val address: String) {
    /** Proof of who is signed in, from the last sign-up or sign-in. */
    var token: String? = null

    suspend fun open(): Storefront {
        val shop = call("GET", "shop")
        val signet = shop.getJSONObject("signet")
        val products = shop.getJSONArray("products").objects().map { Product(it.getString("id"), it.getString("name"), it.getInt("price"), it.optInt("min_age").takeIf { age -> age > 0 }) }
        return Storefront(products, shop.getBoolean("test"), signet.getString("site_key"), signet.getString("base_url"))
    }

    /** Answers the customer's first name. */
    suspend fun signUp(firstName: String, lastName: String, email: String, password: String, session: String?): String =
        signedIn(call("POST", "signup", JSONObject().put("first_name", firstName).put("last_name", lastName).put("email", email).put("password", password).put(SESSION, session)))

    suspend fun logIn(email: String, password: String, session: String?): SignIn {
        val answer = call("POST", "login", JSONObject().put("email", email).put("password", password).put(SESSION, session))
        return if (answer.has("token")) SignIn(signedIn(answer), codeFor = null) else SignIn(customer = null, answer.getString("login"))
    }

    suspend fun enterCode(login: String, code: String, phone: String): String =
        signedIn(call("POST", "login/code", JSONObject().put("login", login).put("code", code).put("phone", phone)))

    /** Who is signed in, and their order that still waits for an ID. */
    suspend fun me(): Pair<String, Order?> = call("GET", "me").let { it.getString("first_name") to it.optJSONObject("order")?.let(::order) }

    suspend fun placeOrder(bag: Map<String, Int>, session: String?): Order {
        val items = JSONArray(bag.map { (id, quantity) -> JSONObject().put("id", id).put("quantity", quantity) })
        return order(call("POST", "orders", JSONObject().put("items", items).put(SESSION, session)))
    }

    suspend fun readOrder(id: String): Order = order(call("GET", "orders/$id"))

    suspend fun startIdCheck(orderId: String): IdCheck = call("POST", "orders/$orderId/id-check", JSONObject()).let { IdCheck(it.getString("url"), it.getString("callback_scheme")) }

    private fun signedIn(answer: JSONObject): String {
        token = answer.getString("token")
        return answer.getString("first_name")
    }

    private fun order(json: JSONObject) = Order(json.getString("id"), Order.Status.valueOf(json.getString("status").uppercase()), json.getInt("total"), json.getInt("min_age"))

    private fun JSONArray.objects() = (0 until length()).map(::getJSONObject)

    private suspend fun call(method: String, path: String, body: JSONObject? = null): JSONObject = withContext(Dispatchers.IO) {
        val http = URL("$address/api/$path").openConnection() as HttpURLConnection
        try {
            http.requestMethod = method
            http.connectTimeout = 5_000
            http.readTimeout = 20_000
            token?.let { http.setRequestProperty("Authorization", "Bearer $it") }
            if (body != null) {
                http.doOutput = true
                http.setRequestProperty("Content-Type", "application/json")
                http.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val status = http.responseCode
            val answer = JSONObject((if (status < 400) http.inputStream else http.errorStream).bufferedReader().use { it.readText() })
            if (status >= 400) throw ShopException(status, answer.getString("message"))
            answer
        } finally {
            http.disconnect()
        }
    }

    private companion object {
        /** The name Signet's server libraries look for in a request. A null session leaves it out, and the server carries on without one. */
        const val SESSION = "signet_session_id"
    }
}
