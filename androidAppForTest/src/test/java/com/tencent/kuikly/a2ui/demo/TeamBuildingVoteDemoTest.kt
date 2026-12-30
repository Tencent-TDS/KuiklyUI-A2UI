package com.tencent.kuikly.a2ui.demo

import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TeamBuildingVoteDemoTest {
    private val surfaceId = "annual_teambuild_2026"

    private fun fixture() = JSONObject(File("src/main/assets/v1_0/a2ui_pages/team-building-vote.json").readText())
        .getJSONArray("messages").getJSONObject(0)

    private fun action(name: String, pollId: String = surfaceId) = JSONObject()
        .put("version", "1.0").put("action", JSONObject().put("name", name)
            .put("context", JSONObject().put("pollId", pollId))).toString()

    @Test
    fun fixtureContainsCompleteV10Surface() {
        val message = fixture()
        assertEquals("1.0", message.getString("version"))
        val create = message.getJSONObject("createSurface")
        assertTrue(create.getBoolean("sendDataModel"))
        assertEquals("kuikly_a2ui_catalog_v1_0.json", create.getString("catalogId"))
        assertEquals(31, create.getJSONArray("components").length())
        assertEquals("128", create.getJSONObject("dataModel").getString("participants"))
    }

    @Test
    fun eachOptionUpdatesBothChartsAndTotalOnce() {
        for ((index, option) in listOf("dali", "sanya", "chengdu", "moganshan").withIndex()) {
            val create = fixture().getJSONObject("createSurface")
            val demo = TeamBuildingVoteDemo(create)
            val initial = create.getJSONObject("dataModel")
            demo.syncDataModel(JSONObject(initial.toString()).put("selectedOptions", JSONArray().put(option)).toString())
            val updates = mutableListOf<JSONObject>()
            val notices = mutableListOf<String>()
            assertTrue(demo.handleAction(surfaceId, action("submit_vote"), updates::add, notices::add))
            val message = updates.single()
            assertEquals("1.0", message.getString("version"))
            assertEquals(surfaceId, message.getJSONObject("updateDataModel").getString("surfaceId"))
            val next = message.getJSONObject("updateDataModel").getJSONObject("value")
            assertEquals("129", next.getString("participants"))
            assertEquals("共 129 票 · 刚刚更新", next.getString("totalVotesText"))
            assertEquals("已提交投票", next.getString("submitLabel"))
            val initialPoints = initial.getJSONArray("results").getJSONObject(0).getJSONArray("points")
            val points = next.getJSONArray("results").getJSONObject(0).getJSONArray("points")
            val slices = next.getJSONArray("slices")
            for (i in 0 until points.length()) {
                val expected = initialPoints.getJSONObject(i).getInt("y") + if (i == index) 1 else 0
                assertEquals(expected, points.getJSONObject(i).getInt("y"))
                assertEquals(expected, slices.getJSONObject(i).getInt("value"))
            }
            demo.handleAction(surfaceId, action("submit_vote"), updates::add, notices::add)
            assertEquals(1, updates.size)
            assertEquals("你已提交投票，请勿重复投票", notices.last())
        }
    }

    @Test
    fun emptyMultipleAndUnknownSelectionsDoNotCount() {
        for (selection in listOf(JSONArray(), JSONArray().put("invalid"), JSONArray().put("dali").put("sanya"))) {
            val create = fixture().getJSONObject("createSurface")
            val demo = TeamBuildingVoteDemo(create)
            demo.syncDataModel(create.getJSONObject("dataModel").put("selectedOptions", selection).toString())
            val notices = mutableListOf<String>()
            demo.handleAction(surfaceId, action("submit_vote"), { fail("Must not publish") }, notices::add)
            assertEquals(listOf("请先选择一个选项再提交"), notices)
        }
    }

    @Test
    fun rulesAndUnrelatedActionsDoNotChangeVotes() {
        val demo = TeamBuildingVoteDemo(fixture().getJSONObject("createSurface"))
        val notices = mutableListOf<String>()
        assertTrue(demo.handleAction(surfaceId, action("view_vote_rules"), { fail("Must not publish") }, notices::add))
        assertTrue(notices.single().contains("本地 Demo"))
        assertFalse(demo.handleAction("other", action("submit_vote"), { fail() }, { fail() }))
        assertFalse(demo.handleAction(surfaceId, action("submit_vote", "other"), { fail() }, { fail() }))
        assertFalse(demo.handleAction(surfaceId, action("other"), { fail() }, { fail() }))
    }
}
