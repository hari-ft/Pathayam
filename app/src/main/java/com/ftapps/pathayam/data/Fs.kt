package com.ftapps.pathayam.data

import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore

object Fs {
    val db: FirebaseFirestore get() = FirebaseFirestore.getInstance()

    fun user(uid: String): DocumentReference = db.collection("users").document(uid)
    fun invite(code: String): DocumentReference = db.collection("invites").document(code)
    fun appVersion(): DocumentReference = db.collection("appConfig").document("version")
    fun households(): CollectionReference = db.collection("households")
    fun household(hid: String): DocumentReference = households().document(hid)
    fun members(hid: String): CollectionReference = household(hid).collection("members")
    fun categories(hid: String): CollectionReference = household(hid).collection("categories")
    fun shops(hid: String): CollectionReference = household(hid).collection("shops")
    fun items(hid: String): CollectionReference = household(hid).collection("items")
    fun history(hid: String, itemId: String): CollectionReference = items(hid).document(itemId).collection("history")
    fun comments(hid: String, itemId: String): CollectionReference = items(hid).document(itemId).collection("comments")
    fun thumbs(hid: String): CollectionReference = household(hid).collection("thumbs")
    fun templates(hid: String): CollectionReference = household(hid).collection("templates")
    fun dishes(hid: String): CollectionReference = household(hid).collection("dishes")
    fun purchases(hid: String): CollectionReference = household(hid).collection("purchases")
    fun prices(hid: String): CollectionReference = household(hid).collection("prices")
    fun billMatches(hid: String): CollectionReference = household(hid).collection("billMatches")
    fun refills(hid: String): CollectionReference = household(hid).collection("refills")
    fun appliances(hid: String): CollectionReference = household(hid).collection("appliances")
    fun loans(hid: String): CollectionReference = household(hid).collection("loans")
    fun activity(hid: String): CollectionReference = household(hid).collection("activity")
    fun billImages(hid: String): CollectionReference = household(hid).collection("billImages")

    val householdDataCollections = listOf(
        "categories", "shops", "items", "thumbs", "templates", "dishes", "purchases",
        "prices", "billMatches", "refills", "appliances", "loans", "activity", "billImages",
    )
}
