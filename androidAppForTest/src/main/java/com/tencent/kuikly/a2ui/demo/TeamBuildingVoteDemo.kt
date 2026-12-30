package com.tencent.kuikly.a2ui.demo

import org.json.JSONArray
import org.json.JSONObject

internal class TeamBuildingVoteDemo(createSurface: JSONObject) {
    private val surfaceId = createSurface.getString("surfaceId")
    private var model = JSONObject(createSurface.getJSONObject("dataModel").toString())
    private val optionIds = (0 until createSurface.getJSONArray("components").length())
        .map { createSurface.getJSONArray("components").getJSONObject(it) }
        .first { it.optString("id") == "votePicker" }
        .getJSONArray("options").let { options ->
            (0 until options.length()).map { options.getJSONObject(it).getString("value") }
        }
    private var submitted = false

    fun syncDataModel(snapshot: String) {
        model = JSONObject(snapshot)
    }

    fun handleAction(
        actionSurfaceId: String,
        actionJson: String,
        publish: (JSONObject) -> Unit,
        notify: (String) -> Unit
    ): Boolean {
        if (actionSurfaceId != surfaceId) return false
        val event = JSONObject(actionJson).optJSONObject("action") ?: return false
        if (event.optJSONObject("context")?.optString("pollId") != surfaceId) return false
        when (event.optString("name")) {
            "view_vote_rules" -> notify("每人限投 1 票，提交后不可重复投票。投票匿名，截止后公布最终结果。\n\n当前为本地 Demo，票数不会上传，重新打开页面恢复初始数据。")
            "submit_vote" -> {
                if (submitted) {
                    notify("你已提交投票，请勿重复投票")
                    return true
                }
                val selection = model.optJSONArray("selectedOptions") ?: JSONArray()
                val index = if (selection.length() == 1) optionIds.indexOf(selection.optString(0)) else -1
                if (index < 0) {
                    notify("请先选择一个选项再提交")
                    return true
                }
                val next = JSONObject(model.toString())
                val points = next.getJSONArray("results").getJSONObject(0).getJSONArray("points")
                val slices = next.getJSONArray("slices")
                points.getJSONObject(index).let { it.put("y", it.getInt("y") + 1) }
                slices.getJSONObject(index).let { it.put("value", it.getInt("value") + 1) }
                val total = (0 until slices.length()).sumOf { slices.getJSONObject(it).getInt("value") }
                next.put("participants", total.toString())
                next.put("totalVotesText", "共 $total 票 · 刚刚更新")
                next.put("submitLabel", "已提交投票")
                next.put("pickerHint", "投票成功 · 每人限投 1 票")
                submitted = true
                model = next
                publish(JSONObject().put("version", "1.0").put("updateDataModel", JSONObject()
                    .put("surfaceId", surfaceId).put("value", next)))
                notify("投票成功：${slices.getJSONObject(index).getString("label")}")
            }
            else -> return false
        }
        return true
    }
}
