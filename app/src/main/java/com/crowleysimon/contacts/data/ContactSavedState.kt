package com.crowleysimon.contacts.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** SavedStateHandle accepts platform primitives, not arbitrary ContactDraft objects.
 * Persist drafts as JSON so row identity and optimistic-write baselines survive recreation. */
internal fun ContactDraft.toSavedJson(): String = JSONObject().apply {
    put("name", name)
    put("phone", phone)
    put("email", email)
    put("note", note)
    put("operationId", operationId)
    put("original", original?.toJson())
    put("source", source?.toJson())
}.toString()

/** Supported saved-state payloads are deliberately limited to contact drafts and snapshots. */
internal inline fun <reified T> String?.fromSavedJson(): T? {
    this ?: return null
    val value = try {
        val json = JSONObject(this)
        when (T::class) {
            ContactDraft::class -> json.toDraft()
            Contact::class -> json.toContact()
            else -> return null
        }
    } catch (_: JSONException) {
        null
    }
    return value as? T
}

internal fun Contact.toSavedJson(): String = JSONObject().apply {
    put("id", id)
    put("lookup", lookupKey)
    put("name", displayName)
    put("phones", JSONArray(phones.map { it.toJson() }))
    put("emails", JSONArray(emails.map { it.toJson() }))
    put("address", address)
    put("note", note)
    put("photo", photoUri)
    put("starred", starred)
    put("groups", JSONArray(groups))
    put("accounts", JSONArray(accountLabels))
    put("readOnly", readOnly)
    put("rawId", rawContactId)
    put("rawAccounts", JSONArray(rawAccounts.map { it.toJson() }))
    put("noteIdentity", noteIdentity?.toJson())
    put("editSource", editSource?.toJson())
}.toString()

private fun JSONObject.toDraft() = ContactDraft(
    name = string("name"), phone = string("phone"), email = string("email"), note = string("note"),
    operationId = optionalString("operationId"), source = optJSONObject("source")?.toEditSource(),
    original = optJSONObject("original")?.toValues(),
)

private fun ContactDraftValues.toJson() = JSONObject().apply {
    put("name", name)
    put("phone", phone)
    put("email", email)
    put("note", note)
}

private fun JSONObject.toValues() = ContactDraftValues(
    string("name"), string("phone"), string("email"), string("note"),
)

private fun JSONObject.toContact() = Contact(
        id = getLong("id"), lookupKey = optionalString("lookup"), displayName = string("name"),
        phones = objects("phones") { toPhone() }, emails = objects("emails") { toEmail() },
        address = optionalString("address"), note = optionalString("note"), photoUri = optionalString("photo"),
        starred = optBoolean("starred", false),
        groups = getJSONArray("groups").let { array -> List(array.length()) { array.getString(it) } },
        accountLabels = getJSONArray("accounts").let { array -> List(array.length()) { array.getString(it) } },
        readOnly = optBoolean("readOnly", false), rawContactId = optionalLong("rawId"),
        rawAccounts = objects("rawAccounts") { toRawAccount() },
        noteIdentity = optJSONObject("noteIdentity")?.toRow(), editSource = optJSONObject("editSource")?.toEditSource(),
    )

private fun ContactRawAccount.toJson() = JSONObject().apply {
    put("id", id)
    put("label", label)
    put("readOnly", readOnly)
}

private fun ContactEditSource.toJson() = JSONObject().apply {
    put("contactId", contactId)
    put("lookupKey", lookupKey)
    put("targetRawContactId", targetRawContactId)
    put("name", name?.toJson())
    put("phone", phone?.toJson())
    put("email", email?.toJson())
    put("note", note?.toJson())
}

private fun PhoneNumber.toJson() = JSONObject().apply {
    put("value", number)
    put("type", type)
    put("label", label)
    put("primary", isPrimary)
    put("identity", identity?.toJson())
}

private fun EmailAddress.toJson() = JSONObject().apply {
    put("value", address)
    put("type", type)
    put("label", label)
    put("primary", isPrimary)
    put("identity", identity?.toJson())
}

private fun ContactRowRef.toJson() = JSONObject().apply {
    put("rawId", rawContactId)
    put("dataId", dataId)
    put("value", value)
    put("readOnly", readOnly)
}

private fun JSONObject.toRawAccount() = ContactRawAccount(getLong("id"), optionalString("label"), getBoolean("readOnly"))
private fun JSONObject.toRow() = ContactRowRef(getLong("rawId"), getLong("dataId"), string("value"), optBoolean("readOnly", false))
private fun JSONObject.toEditSource() = ContactEditSource(
    contactId = getLong("contactId"), lookupKey = optionalString("lookupKey"),
    targetRawContactId = optionalLong("targetRawContactId"),
    name = optJSONObject("name")?.toRow(), phone = optJSONObject("phone")?.toRow(),
    email = optJSONObject("email")?.toRow(), note = optJSONObject("note")?.toRow(),
)
private fun JSONObject.toPhone() = PhoneNumber(
    string("value"), getInt("type"), optionalString("label"), optBoolean("primary", false), optJSONObject("identity")?.toRow(),
)
private fun JSONObject.toEmail() = EmailAddress(
    string("value"), getInt("type"), optionalString("label"), optBoolean("primary", false), optJSONObject("identity")?.toRow(),
)

private fun JSONObject.optionalString(key: String): String? =
    opt(key)?.takeUnless { it === JSONObject.NULL }?.toString()
private fun JSONObject.string(key: String): String = getString(key)
private fun JSONObject.optionalLong(key: String): Long? = if (isNull(key)) null else optLong(key)
private fun <T> JSONObject.objects(key: String, transform: JSONObject.() -> T): List<T> {
    val json = getJSONArray(key)
    return List(json.length()) { json.getJSONObject(it).transform() }
}
