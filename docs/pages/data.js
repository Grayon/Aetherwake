/* ============================================================================
 * 《逐鲸 · Aetherwake》 — Authentic Campaign, Musical & Visual Data Catalog
 * Extracted from GameObject.kt, GameRoute.kt, GameSecondAct.kt, GameKun.kt,
 * LockMusic.kt, Hrtf.kt, Specimen.kt, and docs/screens/timing.json.
 * ============================================================================ */

window.AETHERWAKE_DATA = {
  release: {
    version: "v2.4.0",
    apkUrl: "https://github.com/Grayon/Aetherwake/releases/download/v2.4.0/Aetherwake-v2.4.0.apk",
    trailerUrl: "https://github.com/Grayon/Aetherwake/releases/download/v2.4.0/Aetherwake-Trailer.mp4",
    repoUrl: "https://github.com/Grayon/Aetherwake",
    sha256: "b418fc1ea252b2f5eed7a3a890150c5013268e9a993e95f4abac0b498f7f21c3"
  },

  trilogy: [
    {
      num: "01",
      name: "创世实验台",
      en: "GENESIS LAB",
      desc: "桌面 MR 炼金沙盘与微缩演化",
      url: "https://grayon.github.io/GenesisLab/",
      current: false
    },
    {
      num: "02",
      name: "B-612 信号",
      en: "ECHOES OF B-612",
      desc: "6DoF 气泡飞船与深空星海诗篇",
      url: "https://grayon.github.io/EchoesOfB612/",
      current: false
    },
    {
      num: "03",
      name: "逐鲸",
      en: "AETHERWAKE",
      desc: "两幕十八章全空间翼龙逐鲲空战",
      url: "https://grayon.github.io/Aetherwake/",
      current: true
    }
  ],

  /* Authentic LockMusic.kt MIDI phrases (A4 = 440Hz, 7 PRISM glass locks + 8th FULL chime) */
  phrases: {
    harbour: { label: "HARBOUR", notes: [71, 74, 78, 81, 78, 83, 81, 86], names: "B4 · D5 · F#5 · A5 · F#5 · B5 · A5 · D6" },
    flight:  { label: "FLIGHT · A–D–E", notes: [69, 74, 76, 78, 76, 81, 83, 86], names: "A4 · D5 · E5 · F#5 · E5 · A5 · B5 · D6" },
    cable:   { label: "CABLE", notes: [71, 78, 74, 76, 78, 81, 78, 83], names: "B4 · F#5 · D5 · E5 · F#5 · A5 · F#5 · B5" },
    iron:    { label: "IRON", notes: [69, 74, 77, 79, 81, 77, 84, 86], names: "A4 · D5 · F5 · G5 · A5 · F5 · C6 · D6" },
    furnace: { label: "FURNACE", notes: [69, 72, 76, 79, 76, 81, 84, 88], names: "A4 · C5 · E5 · G5 · E5 · A5 · C6 · E6" },
    dawn:    { label: "DAWN · A–D–E", notes: [74, 76, 81, 83, 78, 81, 86, 88], names: "D5 · E5 · A5 · B5 · F#5 · A5 · D6 · E6" },
    pod:     { label: "POD", notes: [69, 74, 78, 76, 81, 78, 83, 86], names: "A4 · D5 · F#5 · E5 · A5 · F#5 · B5 · D6" },
    rising:  { label: "RISING", notes: [71, 76, 78, 80, 78, 83, 85, 88], names: "B4 · E5 · F#5 · G#5 · F#5 · B5 · C#6 · E6" },
    calf:    { label: "CALF · E–D–A", notes: [76, 74, 69, 76, 78, 81, 83, 86], names: "E5 · D5 · A4 · E5 · F#5 · A5 · B5 · D6" },
    frost:   { label: "FROST", notes: [67, 71, 74, 76, 71, 79, 81, 86], names: "G4 · B4 · D5 · E5 · B4 · G5 · A5 · D6" },
    tide:    { label: "TIDE", notes: [71, 76, 79, 81, 76, 83, 86, 88], names: "B4 · E5 · G5 · A5 · E5 · B5 · D6 · E6" },
    bronze:  { label: "BRONZE", notes: [74, 76, 78, 81, 76, 83, 81, 86], names: "D5 · E5 · F#5 · A5 · E5 · B5 · A5 · D6" },
    ray:     { label: "RAY", notes: [67, 74, 77, 79, 74, 82, 84, 86], names: "G4 · D5 · F5 · G5 · D5 · Bb5 · C6 · D6" },
    lava:    { label: "LAVA", notes: [67, 72, 75, 79, 77, 82, 79, 84], names: "G4 · C5 · Eb5 · G5 · F5 · Bb5 · G5 · C6" },
    ash:     { label: "ASH", notes: [74, 72, 69, 74, 77, 81, 84, 86], names: "D5 · C5 · A4 · D5 · F5 · A5 · C6 · D6" },
    summit:  { label: "SUMMIT", notes: [69, 74, 76, 78, 81, 83, 86, 88], names: "A4 · D5 · E5 · F#5 · A5 · B5 · D6 · E6" },
    sun:     { label: "ECLIPSE", notes: [71, 76, 79, 83, 81, 86, 83, 88], names: "B4 · E5 · G5 · B5 · A5 · D6 · B5 · E6" },
    home:    { label: "HOME · D FINALE", notes: [76, 74, 69, 74, 78, 81, 83, 86], names: "E5 · D5 · A4 · D5 · F#5 · A5 · B5 · D6" }
  },

  /* 18 Real Chapters from GameObject.kt + docs/SHOWCASE.md */
  chapters: [
    {
      num: 1, code: "NIGHT", act: 1, actLabel: "ACT I · 捕鲸舰队",
      title: "夜航", en: "NIGHT DEPARTURE", phase: "DAWN",
      start: "00:00", end: "00:45", sec: 0, alt: 140, altStr: "+140M",
      img: "./screens/departure.jpg", phraseKey: "harbour",
      poetic: "夜港油灯照亮湿漉漉的栈桥。四艘船越过移动的山脊，00:24 翼龙蹬离木板，红巾扬入深蓝云海。",
      note: "00:17.5 巨鲲首声换气 · 地平线恒稳启航"
    },
    {
      num: 2, code: "PASS", act: 1, actLabel: "ACT I · 捕鲸舰队",
      title: "云隘", en: "CLOUD PASS", phase: "DAWN",
      start: "00:45", end: "02:42", sec: 45, alt: 520, altStr: "+520M",
      img: "./screens/arch.jpg", phraseKey: "flight",
      poetic: "楔形护卫迎面而来，按住扳机试第一次八锁清音齐射。01:37 穿过云间石拱，舰队与鲸影重现远方。",
      note: "00:52.4 首次双锁齐射 · 36 ms 错峰光弧"
    },
    {
      num: 3, code: "ABYSS", act: 1, actLabel: "ACT I · 捕鲸舰队",
      title: "深渊", en: "STORM ABYSS", phase: "RESCUE",
      start: "02:42", end: "04:55", sec: 162, alt: 780, altStr: "+780M",
      img: "./screens/battle.jpg", phraseKey: "cable",
      poetic: "顺着鲸背铁索追上五炮绞盘舰，斩断牵引。04:29 暴雨掠过巨鲲瞳孔，少年松开左手，眼睑缓缓合拢。",
      note: "04:04 雷暴绕舰齐射 · 04:29 雨中初遇鲸眼"
    },
    {
      num: 4, code: "ARMADA", act: 1, actLabel: "ACT I · 捕鲸舰队",
      title: "铁幕", en: "IRON ARMADA", phase: "BOSS",
      start: "04:55", end: "06:40", sec: 295, alt: 920, altStr: "+920M",
      img: "./screens/engine.jpg", phraseKey: "iron",
      poetic: "504 米巨尾横扫雷云，79 米捕鲸旗舰横亘航道。06:02 起沿右舷逐座压制十门重型舰炮。",
      note: "旗舰右舷十炮火力压制"
    },
    {
      num: 5, code: "FURNACE", act: 1, actLabel: "ACT I · 捕鲸舰队",
      title: "熔心", en: "THE FURNACE", phase: "BOSS",
      start: "06:40", end: "08:50", sec: 400, alt: 1050, altStr: "+1,050M",
      img: "./screens/wreck.jpg", phraseKey: "furnace",
      poetic: "钻过舰腹转攻左舷，限时破开炉盖与压力核心。08:09.5 巨鲲自云下破浪而出，将整艘旗舰撞成两截。",
      note: "07:17–08:00 限时破炉 · 08:09.5 巨鲲裂舰"
    },
    {
      num: 6, code: "SONG", act: 1, actLabel: "ACT I · 捕鲸舰队",
      title: "鲸歌", en: "WHALE SONG", phase: "ESCORT",
      start: "08:50", end: "10:20", sec: 530, alt: 1580, altStr: "+1,580M",
      img: "./screens/whale.jpg", phraseKey: "dawn",
      poetic: "冲出暴雨云顶，乐队退尽，只留风与呼吸。09:59 朝霞落进巨鲲琥珀色的眼睛，松开扳机，以凝望回答四次蓝光。",
      note: "09:59 鲸眼日出 · 管弦奏响 A–D–E 日出母题"
    },
    {
      num: 7, code: "MIGRATION", act: 1, actLabel: "ACT I · 捕鲸舰队",
      title: "归墟", en: "THE MIGRATION", phase: "ESCORT",
      start: "10:20", end: "13:00", sec: 620, alt: 1850, altStr: "+1,850M",
      img: "./screens/reunion.jpg", phraseKey: "pod",
      poetic: "七头幼鲸陆续自粉金云海会合。跟随发光的领航幼鲸穿云滑翔，聆听巨鲸群的管弦唱和。",
      note: "七头幼鲸云海会合 · 上篇巡游乐章"
    },
    {
      num: 8, code: "MEMORY", act: 1, actLabel: "ACT I · 捕鲸舰队",
      title: "回响", en: "ECHOES OF STORM", phase: "MEMORY",
      start: "13:00", end: "16:37", sec: 780, alt: 1120, altStr: "+1,120M",
      img: "./screens/memory.jpg", phraseKey: "rising",
      poetic: "日照峡谷、夜色、雷云与伤口重新掠过。15:28 仅予十五秒极速再破熔炉，于 16:37 交接第二幕。",
      note: "15:28 十五秒极限再破炉 · 16:37 两幕交接"
    },
    {
      num: 9, code: "MIRROR", act: 2, actLabel: "ACT II · 蚀日",
      title: "镜海", en: "MIRROR SEA", phase: "ICEBOUND",
      start: "16:37", end: "18:15", sec: 997, alt: 40, altStr: "+40M",
      img: "./screens/ice.jpg", phraseKey: "calf",
      poetic: "巨鲲翻身下潜，极光照亮两列冰峰与镜面冰海。翼龙贴水打断电弧，鲸犊将日出 A–D–E 倒过来唱成 E–D–A。",
      note: "17:16 极光冰海贴飞 · 鲸犊倒唱 E–D–A"
    },
    {
      num: 10, code: "FROST", act: 2, actLabel: "ACT II · 蚀日",
      title: "冰庭", en: "FROST COURT", phase: "ICEBOUND",
      start: "18:15", end: "20:00", sec: 1095, alt: -60, altStr: "-60M",
      img: "./screens/hail.jpg", phraseKey: "frost",
      poetic: "蓝色鲸犊游在翼尖前方，一枚鱼雷正在转弯。这一次，你必须比鱼雷更快，替它守住五格蓝色生命。",
      note: "冰隙护送战 · 听声辨位拦截追踪鱼雷"
    },
    {
      num: 11, code: "TIDE", act: 2, actLabel: "ACT II · 蚀日",
      title: "潮门", en: "TIDE GATE", phase: "ABYSSAL",
      start: "20:00", end: "21:50", sec: 1200, alt: -380, altStr: "-380M",
      img: "./screens/tide.jpg", phraseKey: "tide",
      poetic: "深潜海沟，发光巨型水母自暗渊浮升。识破带电伞心阻断触须扫射，机械巨鳐的巨影自阵后斜掠而过。",
      note: "海沟磷光水母带 · 巨鳐黑影初现"
    },
    {
      num: 12, code: "CITY", act: 2, actLabel: "ACT II · 蚀日",
      title: "沉城", en: "SUNKEN CITY", phase: "ABYSSAL",
      start: "21:50", end: "23:40", sec: 1310, alt: -680, altStr: "-680M",
      img: "./screens/trench.jpg", phraseKey: "bronze",
      poetic: "穿行深渊青铜与石砌断塔之间，幽蓝光柱斜穿水域。趁悬链水雷尚未脱链浮起，连环八锁清空雷阵。",
      note: "22:05 深渊最深点 (-680m) · 青铜沉城扫雷"
    },
    {
      num: 13, code: "CURRENT", act: 2, actLabel: "ACT II · 蚀日",
      title: "逆流", en: "COUNTERCURRENT", phase: "ABYSSAL",
      start: "23:40", end: "25:50", sec: 1420, alt: -520, altStr: "-520M",
      img: "./screens/current.jpg", phraseKey: "ray",
      poetic: "三阶段深海头目战：先断机械巨鳐双翼，破背甲，于 25:41 前击穿深层心核，随母鲸巨影破水而出。",
      note: "机械巨鳐 Boss · 双翼 → 背甲 → 心核"
    },
    {
      num: 14, code: "CALDERA", act: 2, actLabel: "ACT II · 蚀日",
      title: "赤渊", en: "VOLCANIC CALDERA", phase: "VOLCANIC",
      start: "25:50", end: "27:40", sec: 1550, alt: 460, altStr: "+460M",
      img: "./screens/magma.jpg", phraseKey: "lava",
      poetic: "火山口将海面照红，黑烟翻涌。瞄准标记自动切换为高对比冰蓝色，左右交替压制四处火山喷口。",
      note: "26:36 冰蓝锁定 (ice_lock) · 四口压制"
    },
    {
      num: 15, code: "ASH", act: 2, actLabel: "ACT II · 蚀日",
      title: "烬雨", en: "ASHFALL", phase: "VOLCANIC",
      start: "27:40", end: "29:30", sec: 1660, alt: 980, altStr: "+980M",
      img: "./screens/ash.jpg", phraseKey: "ash",
      poetic: "炽灰如雨，发射台与扑翼机夹击鲸犊。先截鱼雷再拆炮位，穿过火网护送小鲸安返母鲸身旁。",
      note: "灰烬护航决胜段 · 母子重逢"
    },
    {
      num: 16, code: "ZENITH", act: 2, actLabel: "ACT II · 蚀日",
      title: "天枢", en: "THE ZENITH", phase: "CELESTIAL",
      start: "29:30", end: "31:20", sec: 1770, alt: 2150, altStr: "+2,150M",
      img: "./screens/zenith.jpg", phraseKey: "summit",
      poetic: "沿青铜断塔垂直攀升，31:14 前连破五道天锁。外围锁扣自四枚增至八枚，塔顶缓缓升起一轮黑日。",
      note: "五道天锁垂直攀升 · 黑日升空"
    },
    {
      num: 17, code: "ECLIPSE", act: 2, actLabel: "ACT II · 蚀日",
      title: "蚀日", en: "SOLAR ECLIPSE", phase: "CELESTIAL",
      start: "31:20", end: "33:50", sec: 1880, alt: 3200, altStr: "+3,200M",
      img: "./screens/eclipse.jpg", phraseKey: "sun",
      poetic: "黑日日冕之下，青铜神鸟展开独立反转的羽轮，炽束横扫云海。拆羽腕、破炉壳，于 33:41 前击穿日心。",
      note: "33:10 终极头目 · 蚀日青铜神鸟"
    },
    {
      num: 18, code: "HOME", act: 2, actLabel: "ACT II · 蚀日",
      title: "星归", en: "STARLIGHT HOME", phase: "CELESTIAL",
      start: "33:50", end: "35:00", sec: 2030, alt: 4600, altStr: "+4,600M",
      img: "./screens/ending.jpg", phraseKey: "home",
      poetic: "天空再无一架敌机。五头幼鲸依次唤你应答，大提琴与 E–D–A 合唱响起，最后钢琴轻落在 D 上，目送鲸群升向星海。",
      note: "34:46 放下扳机 · 万鲸升向星海"
    }
  ],

  /* 9 Asymmetric Swiss Art-Book Monograph Plates (12 / 7+5 staggered / 12 / 5+7 staggered / 7+5 / 12) */
  plates: [
    { fig: "FIG. 01", time: "00:00", title: "夜港栈桥 · 启程之前", img: "./screens/title.jpg",   layout: "pano",       caption: "油灯照亮湿木板与盘起的缆绳，骑手红巾以 96 Hz 实时风力约束飘扬。" },
    { fig: "FIG. 02", time: "04:04", title: "雷暴绕舰 · 八道光弧", img: "./screens/battle.jpg",  layout: "major",      caption: "扳机扫锁释放相隔 36 ms 的弧形光弹，沿鲸背铁索追击五炮绞盘舰。" },
    { fig: "FIG. 03", time: "08:11", title: "舰断云开 · 巨鲲破浪", img: "./screens/wreck.jpg",   layout: "minor-down", caption: "压力熔炉击穿，504 米巨鲲从云下将 79 米旗舰撞成两截。" },
    { fig: "FIG. 04", time: "09:59", title: "琥珀鲸眼 · 云隙日出", img: "./screens/whale.jpg",   layout: "pano",       caption: "1:1 空间尺度下以角膜表面锚定近景，整副龙翼只占眼角一隅。" },
    { fig: "FIG. 05", time: "17:16", title: "翡翠极光 · 镜海贴飞", img: "./screens/ice.jpg",     layout: "minor-down", caption: "第二幕潜向镜面冰海，极光下翼龙贴水阻断蓄能电弧。" },
    { fig: "FIG. 06", time: "22:05", title: "青铜沉城 · 悬链扫雷", img: "./screens/trench.jpg",  layout: "major",      caption: "深渊 -680 米断塔间，八锁齐射在悬链水雷浮起前清扫航道。" },
    { fig: "FIG. 07", time: "26:36", title: "赤渊熔岩 · 冰蓝锁定", img: "./screens/magma.jpg",   layout: "major",      caption: "炽红火山口上空，锁定标记自动转为高对比冰蓝色。" },
    { fig: "FIG. 08", time: "34:46", title: "星海归途 · 万鲸合唱", img: "./screens/ending.jpg",  layout: "minor-down", caption: "起飞时抬头见四舰越过鲸背；终曲抬头，游过头顶的是一群小鲸。" },
    { fig: "FIG. 09", time: "33:10", title: "黑日天穹 · 青铜神鸟", img: "./screens/eclipse.jpg", layout: "pano",       caption: "日全食下青铜羽轮独立反转，炽红光束横扫苍穹。" }
  ]
};
