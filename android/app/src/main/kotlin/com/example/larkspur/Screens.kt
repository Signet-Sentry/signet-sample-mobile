package com.example.larkspur

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
fun Larkspur(model: ShopModel, onCheckId: () -> Unit) {
    val ui = model.ui
    Scaffold(topBar = { TopBar(ui.customer, model::signOut) }, containerColor = MaterialTheme.colorScheme.background) { inside ->
        Box(Modifier.padding(top = inside.calculateTopPadding()).fillMaxSize()) {
            val store = ui.store
            when {
                store == null -> Connect(model)
                ui.codeFor != null -> EnterCode(model, store)
                ui.customer == null -> Account(model, store)
                ui.order != null -> OrderStatus(model, ui.order, ui.customer, onCheckId)
                else -> Products(model, store)
            }
        }
    }
}

@Composable
private fun TopBar(customer: String?, signOut: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(Pine).statusBarsPadding().height(56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_mountain), contentDescription = null, Modifier.size(52.dp), tint = Color.White)
        Text("Larkspur", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        if (customer != null) TextButton(signOut) { Text("Sign out", color = Color.White) }
    }
}

/** Shown until the shop's server answers: on your own phone, type the address the server printed when it started. */
@Composable
private fun Connect(model: ShopModel) = Form(model) {
    var address by rememberSaveable { mutableStateOf(model.address) }
    Heading("Where is the shop?", "On your own phone, type the address that the shop's server printed when it started.")
    Field(address, { address = it }, "Server address", KeyboardType.Uri)
    Go(if (model.ui.busy) "Looking for the shop" else "Open the shop", model) { model.open(address) }
}

@Composable
private fun Account(model: ShopModel, store: Storefront) = Form(model) {
    var isNew by rememberSaveable { mutableStateOf(true) }
    var firstName by rememberSaveable { mutableStateOf("") }
    var lastName by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }   // not rememberSaveable: Android would keep it with the app's saved state

    if (isNew) Heading("Create an account", "Your name as it is on your ID.") else Heading("Welcome back", "Sign in to order.")
    if (isNew) {
        Field(firstName, { firstName = it }, "First name", capitals = true)
        Field(lastName, { lastName = it }, "Last name", capitals = true)
    }
    Field(email, { email = it }, "Email", KeyboardType.Email)
    Field(password, { password = it }, "Password", KeyboardType.Password)
    Go(if (isNew) "Create account" else "Sign in", model) { if (isNew) model.signUp(firstName, lastName, email, password) else model.logIn(email, password) }
    Quiet(if (isNew) "I have an account" else "I am new here", model) { isNew = !isNew }
    if (store.test) Note("Test keys: an email that starts with test_review or test_deny shows the other ways this can go.")
}

@Composable
private fun EnterCode(model: ShopModel, store: Storefront) = Form(model) {
    var code by rememberSaveable { mutableStateOf("") }
    Heading("Is it you?", "We do not know this phone yet, so we sent you a code.")
    Field(code, { code = it }, "Code", KeyboardType.Number)
    Go("Continue", model) { model.enterCode(code) }
    Quiet("Start again", model, model::signOut)
    Note(if (store.test) "Test keys: the code is 123456." else "This sample prints the code where its server runs.")
}

@Composable
private fun Products(model: ShopModel, store: Storefront) {
    val ui = model.ui
    val total = store.products.sumOf { it.price * (ui.bag[it.id] ?: 0) }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Heading("For your next trip", "Hello ${ui.customer}. What do you need?") }
            items(store.products, key = { it.id }) { ProductCard(it, ui.bag[it.id] ?: 0) { more -> model.put(it, more) } }
        }
        Column(Modifier.fillMaxWidth().background(Color.White).navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Problem(ui.message)
            Go(if (total == 0) "Your bag is empty" else "Place order: $$total", model, enabled = total > 0, onClick = model::placeOrder)
            Text("This is a sample: no payment is taken.", Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun ProductCard(product: Product, quantity: Int, put: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)).background(Mist), Alignment.Center) {
            Image(painterResource(picture(product.id)), contentDescription = null, Modifier.size(44.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(product.name, style = MaterialTheme.typography.titleMedium)
            Text("$${product.price}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            product.minAge?.let { Text("$it+, with an ID check", color = Pine, style = MaterialTheme.typography.labelMedium) }
        }
        if (quantity > 0) {
            Step("−", "One ${product.name} less") { put(-1) }
            Text("$quantity", fontWeight = FontWeight.SemiBold)
        }
        Step("+", "Add ${product.name}") { put(1) }
    }
}

@Composable
private fun Step(sign: String, does: String, onClick: () -> Unit) =
    FilledTonalIconButton(onClick, Modifier.semantics { contentDescription = does }) { Text(sign, style = MaterialTheme.typography.titleLarge) }

@DrawableRes
private fun picture(id: String) = when (id) {
    "pack" -> R.drawable.product_pack
    "base" -> R.drawable.product_base
    "stove" -> R.drawable.product_stove
    else -> R.drawable.product_knife
}

/** Says what happens next, and nothing about why: a fraudster reads this screen too. */
@Composable
private fun OrderStatus(model: ShopModel, order: Order, customer: String, onCheckId: () -> Unit) = Form(model) {
    when (order.status) {
        Order.Status.PLACED -> {
            Heading("Thank you, $customer", "Your order of $${order.total} is on its way.")
            Go("Back to the shop", model, onClick = model::closeOrder)
        }
        Order.Status.NEEDS_ID -> {
            Heading("Show your ID to finish", if (order.minAge > 0) "This order is for people of ${order.minAge} and over." else "We want to be sure that it is you.")
            Text("Have your driver's license, ID card or passport ready. You take a photo of it and of yourself, and it takes about a minute.")
            Go("Check my ID", model, onClick = onCheckId)
            Quiet("Not now", model, model::closeOrder)
        }
        Order.Status.CHECKING -> {
            Heading("Checking your ID", "This takes a few seconds.")
            if (model.ui.busy) CircularProgressIndicator() else Go("Look again", model) { model.idCheckClosed() }
        }
        Order.Status.HELD -> {
            Heading("We are looking at your ID", "A person has to see it first. Your order of $${order.total} waits here meanwhile.")
            Go("Look again", model) { model.idCheckClosed() }
            Quiet("Back to the shop", model, model::closeOrder)
        }
        Order.Status.DECLINED -> {
            Heading("We cannot take this order", "Nothing was charged. Write to help@larkspur.example if you think that is wrong.")
            Go("Back to the shop", model, onClick = model::closeOrder)
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------- pieces

@Composable
private fun Form(model: ShopModel, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding().padding(20.dp), Arrangement.spacedBy(14.dp)) {
        content()
        Problem(model.ui.message)
    }

@Composable
private fun Heading(title: String, text: String) = Column(Modifier.padding(vertical = 6.dp), Arrangement.spacedBy(4.dp)) {
    Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: String, type: KeyboardType = KeyboardType.Text, capitals: Boolean = false) = OutlinedTextField(
    value, onChange, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(12.dp),
    visualTransformation = if (type == KeyboardType.Password) PasswordVisualTransformation() else VisualTransformation.None,
    keyboardOptions = KeyboardOptions(if (capitals) KeyboardCapitalization.Words else KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = type),
)

@Composable
private fun Go(label: String, model: ShopModel, enabled: Boolean = true, onClick: () -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    Button({
        keyboard?.hide()   // the shop's answer may be behind it
        onClick()
    }, Modifier.fillMaxWidth().height(52.dp), enabled = enabled && !model.ui.busy, shape = RoundedCornerShape(12.dp)) { Text(label, style = MaterialTheme.typography.titleMedium) }
}

@Composable
private fun Quiet(label: String, model: ShopModel, onClick: () -> Unit) = TextButton(onClick, Modifier.fillMaxWidth(), enabled = !model.ui.busy) { Text(label) }

@Composable
private fun Note(text: String) =
    Text(text, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Sand).padding(14.dp), style = MaterialTheme.typography.bodyMedium)

@Composable
private fun Problem(message: String?) {
    if (message != null) Text(message, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.errorContainer).padding(14.dp), color = MaterialTheme.colorScheme.onErrorContainer)
}
