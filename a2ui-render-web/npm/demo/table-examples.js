const rows = [
  ['SO-2401', '燕麦拿铁', '12', '216.00', '是'],
  ['SO-2402', '冷萃咖啡', '8', '176.00', '是'],
  ['SO-2403', '抹茶拿铁', '5', '125.00', '否'],
  ['SO-2404', '焦糖玛奇朵', '9', '243.00', '是'],
  ['SO-2405', '美式咖啡', '15', '225.00', '否'],
  ['SO-2406', '生椰拿铁', '6', '168.00', '是'],
];

export const tableExamples = [{
  id: 'order-table',
  label: '订单明细表',
  summary: 'Card 内嵌 Table：类型对齐、斑马纹、行点击与数据绑定',
  source: 'a2ui-render-web/npm/demo/table-examples.js',
  messages: [
    { version: '1.0', createSurface: { surfaceId: 'demo-order-table', catalogId: 'kuikly_a2ui_catalog_v1_0.json' } },
    { version: '1.0', updateDataModel: { surfaceId: 'demo-order-table', value: { rows } } },
    { version: '1.0', updateComponents: { surfaceId: 'demo-order-table', components: [
      { id: 'root', component: 'Card', child: 'content', styles: { backgroundColor: 'bg_primary', borderColor: 'card_border' } },
      { id: 'content', component: 'Column', align: 'stretch', children: ['heading', 'table', 'hint', 'control'] },
      { id: 'heading', component: 'Column', align: 'stretch', children: ['title', 'subtitle'], styles: { paddingBottom: 12 } },
      { id: 'title', component: 'Text', text: '本周订单明细', styles: { color: 'brand_primary', fontWeight: 'semibold', margin: 0 } },
      { id: 'subtitle', component: 'Text', text: '数量与金额右对齐，已发货居中；点击表格行记录事件。', variant: 'caption' },
      {
        id: 'table', component: 'Table',
        columns: [
          { title: '订单号' },
          { title: '商品' },
          { title: '数量', type: 'number' },
          { title: '金额', type: 'number' },
          { title: '已发货', type: 'boolean' },
        ],
        rows: { '@path': '/rows' },
        options: { striped: true },
        action: { event: { name: 'tableClicked', context: { demo: 'orderTable' } } },
      },
      { id: 'hint', component: 'Text', text: '窄宽度下可横向滚动查看全部列；表格高度随内容收缩。', variant: 'caption', styles: { marginTop: 12 } },
      { id: 'control', component: 'Button', child: 'control-label', variant: 'primary', action: { event: { name: 'exportOrders', context: { demo: 'orderTable' } } } },
      { id: 'control-label', component: 'Text', text: '导出明细' },
    ] } },
  ],
}];
