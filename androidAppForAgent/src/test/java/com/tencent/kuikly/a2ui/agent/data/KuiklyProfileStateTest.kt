package com.tencent.kuikly.a2ui.agent.data

import com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class KuiklyProfileStateTest {
    private val profile = RendererProfile.KUIKLY
    private fun capabilities(selected: RendererProfile = profile) = JSONObject()
        .put("id", selected.id).put("protocolVersion", "1.0").put("catalogId", selected.catalogId).put("styles", selected.styles)
    private fun snapshot(selected: RendererProfile = profile, cards: JSONArray = JSONArray(), cursor: Int = 0) = JSONObject()
        .put("sessionId", "session").put("capabilities", capabilities(selected)).put("lastEventId", cursor)
        .put("activeRunId", JSONObject.NULL).put("messages", JSONArray()).put("cards", cards).put("recentCardIds", JSONArray().put("card"))
    private fun serialized(card: CardDocument) = JSONObject().put("sessionId", "session").put("cardId", card.id)
        .put("surfaceId", card.surfaceId).put("revision", card.revision).put("status", card.status).put("editable", card.editable)
        .put("replayMessages", JSONArray(card.replay.map(::JSONObject)))
    private fun component(id: String, name: String) = JSONObject().put("id", id).put("component", name)
    private fun components() = JSONArray()
        .put(component("root", "Column").put("children", JSONArray().put("text").put("icon").put("chart").put("table"))
            .put("styles", JSONObject().put("padding", 12)))
        .put(component("text", "Text").put("text", JSONObject().put("@call", "formatString")
            .put("catalogId", profile.catalogId).put("args", JSONObject().put("value", JSONObject().put("@path", "/value"))))
            .put("styles", JSONObject().put("fontSize", 20).put("color", "#123456")))
        .put(component("icon", "Icon").put("name", "custom_symbol").put("size", 32))
        .put(component("chart", "Chart").put("type", "pie")
            .put("chartData", JSONArray().put(JSONObject().put("label", "A").put("value", 3))))
        .put(component("table", "Table").put("columns", JSONArray().put(JSONObject().put("title", "Name").put("width", 120)))
            .put("rows", JSONArray().put(JSONArray().put("A"))))
    private fun create(surface: String = "surface", selected: RendererProfile = profile, values: JSONArray = components()) = JSONObject()
        .put("version", "1.0").put("createSurface", JSONObject().put("surfaceId", surface).put("catalogId", selected.catalogId)
            .put("dataModel", JSONObject().put("value", "initial")).put("components", values))
    private fun update(type: String, body: JSONObject) = JSONObject().put("version", "1.0").put(type, body)
    private fun event(id: Int, payload: JSONObject, base: Int = 0, revision: Int = 1, surface: String = "surface", type: String = "a2ui.message") = JSONObject()
        .put("sessionId", "session").put("eventId", id).put("type", type).put("runId", "run").put("messageId", "message")
        .put("cardId", "card").put("surfaceId", surface).put("baseCardRevision", base).put("cardRevision", revision)
        .put("messageIndex", 0).put("messageCount", 1).put("payload", payload)
    private fun store(selected: RendererProfile = profile): ChatStateStore {
        val pending = CardDocument("card", "surface", 0, "pending", false, emptyList(), profile = selected)
        return ChatStateStore().apply { snapshot(snapshot(selected, JSONArray().put(serialized(pending)))) }
    }
    private fun rejects(block: () -> Unit) {
        assertTrue("Invalid identity or capability must fail closed", runCatching(block).exceptionOrNull() is SyncRequired)
    }

    @Test fun bundledCapabilitiesAreImplementedAndIncludeKuiklyChartAndTable() {
        val registry = A2UICapabilityRegistry.bundled()
        val actual = registry.capabilities()["1.0"] as Map<*, *>
        val advertised = profile.capabilities().getJSONObject("1.0").getJSONArray("supportedCatalogIds")
        val ids = (0 until advertised.length()).map { advertised.getString(it) }.toSet()
        assertEquals((actual["supportedCatalogIds"] as List<*>).filterIsInstance<String>().toSet() + RpcCall.CATALOG_ID, ids)
        assertTrue(registry.supportsComponent(profile.catalogId, "Chart"))
        assertTrue(registry.supportsComponent(profile.catalogId, "Table"))
        assertFalse(registry.supportsComponent(RendererProfile.BASIC.catalogId, "Chart"))
        assertFalse(registry.supportsComponent(RendererProfile.BASIC.catalogId, "Table"))
    }

    @Test fun knownProfilesParseAndUnknownProfileCatalogOrMemberFailClosed() {
        RendererProfile.entries.forEach { selected -> assertEquals(selected, RendererProfile.parse(capabilities(selected))) }
        listOf(
            capabilities().put("id", "future-v2"),
            capabilities().put("catalogId", "future.json"),
            capabilities().put("catalogId", RendererProfile.BASIC.catalogId),
            capabilities().put("protocolVersion", "2.0"),
            capabilities().put("styles", false),
            capabilities().put("components", JSONArray().put("UnknownComponent")),
            capabilities().put("functions", JSONArray().put("unknownFunction"))
        ).forEach { invalid -> rejects { RendererProfile.parse(invalid) } }
    }

    @Test fun createSessionPinsRequestedProfileAndLocalBindingSurvivesSnapshot() {
        val store = ChatStateStore()
        store.confirmSession(JSONObject().put("sessionId", "session").put("capabilities", capabilities()), profile)
        assertEquals(profile, store.profile)
        val restored = ChatStateStore(store.sessionId, RendererProfile.fromId(store.profile.id))
        restored.snapshot(snapshot())
        assertEquals(store.sessionId, restored.sessionId)
        assertEquals(profile, restored.profile)
        rejects { restored.snapshot(snapshot(RendererProfile.BASIC)) }
        rejects { restored.snapshot(snapshot().put("sessionId", "other-session")) }
        rejects { ChatStateStore().confirmSession(JSONObject().put("sessionId", "session")
            .put("capabilities", capabilities(RendererProfile.BASIC)), profile) }
        rejects { RendererProfile.fromId("future-v2") }
    }

    @Test fun kuiklyStylesIconChartAndTableSurviveCanonicalReplay() {
        val document = UiStateDocument.apply(UiStateDocument.empty(), listOf(create()), profile = profile)
        val replay = UiStateDocument.replay(document)
        val restored = UiStateDocument.restore(replay, profile)
        assertEquals(document.toString(), restored.toString())
        val surface = restored.getJSONObject("surfaces").getJSONObject("surface")
        val stored = surface.getJSONObject("components")
        assertEquals(profile.catalogId, surface.getString("catalogId"))
        assertEquals(20, stored.getJSONObject("text").getJSONObject("styles").getInt("fontSize"))
        assertEquals("custom_symbol", stored.getJSONObject("icon").getString("name"))
        assertEquals(32, stored.getJSONObject("icon").getInt("size"))
        assertEquals(3, stored.getJSONObject("chart").getJSONArray("chartData").getJSONObject(0).getInt("value"))
        assertEquals("A", stored.getJSONObject("table").getJSONArray("rows").getJSONArray(0).getString(0))
    }

    @Test fun absentSurfaceCatalogUsesNegotiatedDefaultAndPersistsIdentity() {
        val envelope = create().apply { getJSONObject("createSurface").remove("catalogId") }
        val replay = UiStateDocument.replay(UiStateDocument.apply(UiStateDocument.empty(), listOf(envelope), profile = profile))
        assertEquals(profile.catalogId, JSONObject(replay.single()).getJSONObject("createSurface").getString("catalogId"))
        rejects { UiStateDocument.restore(replay, RendererProfile.BASIC) }
    }

    @Test fun basicContinuesToRejectStylesIconSizeChartTableAndKuiklyIdentity() {
        listOf(
            component("root", "Text").put("text", "text").put("styles", JSONObject().put("fontSize", 20)),
            component("root", "Icon").put("name", "home").put("size", 32),
            component("root", "Chart"), component("root", "Table")
        ).forEach { extended -> rejects {
            UiStateDocument.apply(UiStateDocument.empty(), listOf(create(selected = RendererProfile.BASIC, values = JSONArray().put(extended))))
        } }
        rejects { UiStateDocument.apply(UiStateDocument.empty(), listOf(create())) }
        val basic = create(selected = RendererProfile.BASIC, values = JSONArray().put(component("root", "Text").put("text", "basic")))
        assertEquals(1, UiStateDocument.restore(UiStateDocument.replay(UiStateDocument.apply(UiStateDocument.empty(), listOf(basic))))
            .getJSONObject("surfaces").length())
    }

    @Test fun unknownAndUnnegotiatedSurfaceCatalogsAreRejected() {
        listOf("unknown.json", RpcCall.CATALOG_ID, RendererProfile.BASIC.catalogId).forEach { catalog ->
            val envelope = create().apply { getJSONObject("createSurface").put("catalogId", catalog) }
            rejects { UiStateDocument.apply(UiStateDocument.empty(), listOf(envelope), profile = profile) }
        }
        val envelope = create(values = JSONArray().put(component("root", "FutureComponent")))
        rejects { UiStateDocument.apply(UiStateDocument.empty(), listOf(envelope), profile = profile) }
    }

    @Test fun explicitComponentAndFunctionReferencesMustMatchSurfaceIdentity() {
        listOf("future.json", RendererProfile.BASIC.catalogId, RpcCall.CATALOG_ID).forEach { catalog ->
            val explicit = component("root", "Text").put("text", "text").put("@catalogId", catalog)
            rejects { UiStateDocument.apply(UiStateDocument.empty(), listOf(create(values = JSONArray().put(explicit))), profile = profile) }
            val function = component("root", "Text").put("text", JSONObject().put("@call", "formatString").put("catalogId", catalog))
            rejects { UiStateDocument.apply(UiStateDocument.empty(), listOf(create(values = JSONArray().put(function))), profile = profile) }
        }
        val unknown = component("root", "Text").put("text", JSONObject().put("@call", "notImplemented"))
        rejects { UiStateDocument.apply(UiStateDocument.empty(), listOf(create(values = JSONArray().put(unknown))), profile = profile) }
        val valid = component("root", "Text").put("@catalogId", profile.catalogId).put("text", JSONObject().put("@call", "@index"))
        assertEquals(1, UiStateDocument.apply(UiStateDocument.empty(), listOf(create(values = JSONArray().put(valid))), profile = profile)
            .getJSONObject("surfaces").length())
    }

    @Test fun atomicPatchPreservesExtensionsAndSnapshotRecoveryContinuesAtCursor() {
        val store = store()
        store.consume(event(1, create()))
        val original = store.cards.getValue("card")
        val chart = components().objects().first { it.getString("id") == "chart" }.apply {
            getJSONArray("chartData").getJSONObject(0).put("value", 8)
        }
        val chartPatch = update("updateComponents", JSONObject().put("surfaceId", "surface").put("components", JSONArray().put(chart)))
        val dataPatch = update("updateDataModel", JSONObject().put("surfaceId", "surface").put("path", "/value").put("value", "patched"))
        store.consume(event(2, chartPatch, 1, 2).put("messageCount", 2))
        assertEquals(original, store.cards.getValue("card"))
        store.consume(event(3, dataPatch, 1, 2).put("messageCount", 2).put("messageIndex", 1))
        val committed = store.cards.getValue("card")
        assertEquals(2, committed.revision)
        assertEquals(2, committed.incrementalEnvelopes.size)
        assertEquals(profile, committed.profile)
        val saved = JSONObject(snapshot(cards = JSONArray().put(serialized(committed)), cursor = 3).toString())
        val restored = ChatStateStore("session", profile).apply { snapshot(saved) }
        assertEquals(committed.replay, restored.cards.getValue("card").replay)
        assertFalse(restored.consume(event(3, dataPatch, 1, 2)))
        restored.consume(event(4, dataPatch, 2, 3))
        val replay = restored.cards.getValue("card").replay
        val document = UiStateDocument.restore(replay, profile).getJSONObject("surfaces").getJSONObject("surface")
        assertEquals("patched", document.getJSONObject("dataModel").getString("value"))
        assertEquals(8, document.getJSONObject("components").getJSONObject("chart").getJSONArray("chartData").getJSONObject(0).getInt("value"))
        assertEquals(20, document.getJSONObject("components").getJSONObject("text").getJSONObject("styles").getInt("fontSize"))
    }

    @Test fun patchCannotChangeCatalogAndInvalidSnapshotIsAtomic() {
        val store = store()
        store.consume(event(1, create()))
        val original = store.cards.getValue("card")
        val invalid = update("updateComponents", JSONObject().put("surfaceId", "surface").put("catalogId", RendererProfile.BASIC.catalogId)
            .put("components", JSONArray().put(component("text", "Text").put("text", "changed"))))
        rejects { store.consume(event(2, invalid, 1, 2)) }
        assertEquals(original, store.cards.getValue("card"))
        assertEquals(1L, store.cursor)
        val alteredReplay = create().apply { getJSONObject("createSurface").put("catalogId", "future.json") }
        val invalidCard = serialized(original).put("replayMessages", JSONArray().put(alteredReplay))
        rejects { store.snapshot(snapshot(cards = JSONArray().put(invalidCard), cursor = 100)) }
        assertEquals(original, store.cards.getValue("card"))
        assertEquals(1L, store.cursor)
        assertEquals(profile, store.profile)
    }

    @Test fun interruptedKuiklyPatchSnapshotClearsPartialCommitAndKeepsExtensions() {
        val store = store()
        store.consume(event(1, create()))
        val original = store.cards.getValue("card")
        val patch = update("updateDataModel", JSONObject().put("surfaceId", "surface").put("path", "/value").put("value", "partial"))
        store.consume(event(2, patch, 1, 2).put("messageCount", 2))
        assertTrue(store.hasPendingCommit)
        store.snapshot(snapshot(cards = JSONArray().put(serialized(original)), cursor = 2))
        assertFalse(store.hasPendingCommit)
        assertEquals(original.replay, store.cards.getValue("card").replay)
        assertEquals(profile, store.cards.getValue("card").profile)
    }

    @Test fun kuiklyReplaceCreatesNewSurfaceAndRetainsExtensionsAfterRestore() {
        val store = store()
        store.consume(event(1, create()))
        val deletion = update("deleteSurface", JSONObject().put("surfaceId", "surface"))
        store.consume(event(2, deletion, 1, 2, "replacement", "card.replaced").put("messageCount", 2))
        store.consume(event(3, create("replacement"), 1, 2, "replacement").put("messageCount", 2).put("messageIndex", 1))
        val card = store.cards.getValue("card")
        val document = UiStateDocument.restore(card.replay, card.profile).getJSONObject("surfaces")
        assertEquals("replacement", card.surfaceId)
        assertFalse(document.has("surface"))
        assertTrue(document.getJSONObject("replacement").getJSONObject("components").has("table"))
        val restored = ChatStateStore().apply { snapshot(snapshot(cards = JSONArray().put(serialized(card)), cursor = 3)) }
        assertEquals(card.replay, restored.cards.getValue("card").replay)
    }
}
