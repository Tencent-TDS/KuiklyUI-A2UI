const types = [
  ['pie', '饼图'], ['doughnut', '环形图'], ['line', '折线图'], ['area', '面积图'],
  ['bar', '柱状图'], ['scatter', '散点图'], ['radar', '雷达图'],
];

function chartData(type) {
  if (type === 'pie' || type === 'doughnut') return [
    { label: '线上', value: 45 }, { label: '门店', value: 35 }, { label: '其他', value: 20 },
  ];
  if (type === 'radar') return {
    dimensions: ['速度', '质量', '覆盖', '价值', '规模'].map((label) => ({ label, maxValue: 100 })),
    series: [
      { name: '本月', values: [85, 60, 90, 70, 80] },
      { name: '上月', values: [60, 80, 55, 85, 65] },
    ],
  };
  return [
    { name: '本月', values: [20, 45, 30, 65, 40] },
    { name: '上月', values: [35, 25, 55, 40, 60] },
  ].map(({ name, values }) => ({ name, points: values.map((y, x) => ({ label: `${x + 1}月`, x, y })) }));
}

export const chartExamples = types.map(([type, label]) => ({
  id: `chart-${type}`,
  label: `图表 · ${label}`,
  summary: '真实 KuiklyChart 绘制；检查数据点击、图例和 SDK Action',
  source: 'a2ui-render-web/npm/demo/chart-examples.js',
  messages: [
    { version: '1.0', createSurface: { surfaceId: `demo-chart-${type}`, catalogId: 'kuikly_a2ui_catalog_v1_0.json' } },
    { version: '1.0', updateDataModel: { surfaceId: `demo-chart-${type}`, value: { chartData: chartData(type) } } },
    { version: '1.0', updateComponents: { surfaceId: `demo-chart-${type}`, components: [
      { id: 'root', component: 'Column', align: 'stretch', children: ['heading', 'chart', 'hint', 'control'], styles: { padding: 16 } },
      { id: 'heading', component: 'Text', text: `${label}交互检查`, variant: 'h3' },
      {
        id: 'chart', component: 'Chart', type, title: '渠道业务报表', chartData: { '@path': '/chartData' },
        styles: { height: 320 },
        options: { showLegend: true, showPoints: true, animation: { enabled: false } },
        action: { event: { name: 'chartSelected', context: { chartType: type } } },
      },
      { id: 'hint', component: 'Text', text: '点击数据点、柱形或扇区查看选中效果；点击图例切换显隐。关闭“发送图表 Action”后仍可交互，但不发送业务事件。空白不触发 Action。' },
      { id: 'control', component: 'Button', child: 'control-label', action: { event: { name: 'chartControl', context: { chartType: type } } } },
      { id: 'control-label', component: 'Text', text: '验证普通按钮事件' },
    ] } },
  ],
}));
