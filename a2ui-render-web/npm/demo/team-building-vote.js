export function createTeamBuildingVoteDemo(messages, publish, notify) {
  const create = messages.find((message) => message.createSurface?.surfaceId === 'annual_teambuild_2026')?.createSurface;
  if (!create?.dataModel || !Array.isArray(create.components)) return null;
  const picker = create.components.find((component) => component.id === 'votePicker');
  if (!Array.isArray(picker?.options)) return null;
  const optionIds = picker.options.map((option) => option.value);
  let model = structuredClone(create.dataModel);
  let submitted = false;

  return {
    syncDataModel(snapshot) { model = structuredClone(snapshot); },
    handleAction(event) {
      const action = event.action?.action;
      if (event.surfaceId !== create.surfaceId || action?.context?.pollId !== create.surfaceId) return false;
      if (action.name === 'view_vote_rules') {
        notify('每人限投 1 票，提交后不可重复投票。投票匿名，截止后公布最终结果。\n\n当前为本地 Demo，票数不会上传，恢复示例后回到初始数据。', true);
        return true;
      }
      if (action.name !== 'submit_vote') return false;
      if (submitted) {
        notify('你已提交投票，请勿重复投票');
        return true;
      }
      const selection = model.selectedOptions;
      const index = Array.isArray(selection) && selection.length === 1 ? optionIds.indexOf(selection[0]) : -1;
      if (index < 0) {
        notify('请先选择一个选项再提交');
        return true;
      }
      const next = structuredClone(model);
      next.results[0].points[index].y += 1;
      next.slices[index].value += 1;
      const total = next.slices.reduce((sum, slice) => sum + slice.value, 0);
      next.participants = String(total);
      next.totalVotesText = `共 ${total} 票 · 刚刚更新`;
      next.submitLabel = '已提交投票';
      next.pickerHint = '投票成功 · 每人限投 1 票';
      submitted = true;
      model = next;
      publish({ version: '1.0', updateDataModel: { surfaceId: create.surfaceId, value: next } });
      notify(`投票成功：${next.slices[index].label}`);
      return true;
    },
  };
}
