# 热榜平台与渠道核对 · 2026-12-19

对照开发库与[统一目录](canonical-channel-catalog.json)，逐条核对 6,813 个系统固定渠道的 ID、配置哈希和能力标记。核对开始时 6,804 个可以直接订阅，9 个已标热榜的渠道处于维护中。2,884 个参数模板和用户实例不参与公共热榜。

| 范围 | 调整前平台 | 调整前渠道 | 调整后平台 | 调整后渠道 |
| --- | ---: | ---: | ---: | ---: |
| 已配置热榜 | 61 | 86 | 73 | 170 |
| 开发库通过热榜筛选 | 56 | 77 | 68 | 161 |

新增 84 个渠道涉及 21 个平台，其中 12 个首次进入本次目录的热榜。优先检查固定路由、参数默认值和来源说明，再用 Feed 标题、条目和顺序核对榜单。抓取结果是本次样本，采集状态会随上游变化。原有热榜保留原判定。

## 新增的 12 个热榜平台

| 平台 | 主榜 | 其他榜单 |
| --- | --- | --- |
| 爱发电 | 爱发电-创作者 (按 所有/人气) | — |
| Bangumi 番组计划 | BangumiTV 成员关注动画榜 | BangumiTV 成员关注游戏榜 |
| 爆料公社 | 爆料公社熱門動態 | — |
| はてラボ | はてな匿名ダイアリー - 人気記事アーカイブ | — |
| HyperDash | Top Traders | — |
| Massachusetts Institute of Technology | OpenCourseWare Most visited courses of the month | — |
| Quicker | 受欢迎的动作 - Quicker | — |
| 深圳新闻网 | 排行榜 | — |
| 百度贴吧 | 百度贴吧 ‧ 热议榜 | — |
| 理想生活实验室 | 最热 | — |
| 中文播客榜 | 热门节目 | 新锐节目、热门播客、新锐播客 |
| Zread | 热门项目 | — |

## 新标记的 84 个渠道

其中 79 个原先按关注采集，豆瓣北美票房榜、HyperDash Top Traders、什么值得买周热门及两个品类榜原先手动采集。现均按热榜主动采集，同时保留订阅。原生 Feed 直接列地址，其他来源列 RSSHub 路由。

本次逐路由检查共收到 3,989 条记录。开发库回读时有 84 个新增渠道已写入排名，共 3,989 条。

| 平台 | 渠道 | 位置 | 样本条数 | 已入榜条数 | 来源 |
| --- | --- | --- | ---: | ---: | --- |
| 一亩三分地 | 一亩三分地 - 创业热门帖子 | 分榜 | 10 | 10 | `/1point3acres/category/%E5%88%9B%E4%B8%9A` |
| 一亩三分地 | 一亩三分地 - h1b热门帖子 | 分榜 | 10 | 10 | `/1point3acres/category/h1b` |
| 一亩三分地 | 一亩三分地 - 职场达人热门帖子 | 分榜 | 10 | 10 | `/1point3acres/section/345` |
| 一亩三分地 | 一亩三分地 - 投资理财热门帖子 | 分榜 | 10 | 10 | `/1point3acres/section/400` |
| 爱发电 | 爱发电-创作者 (按 所有/人气) | 主榜 | 17 | 17 | `/afdian/explore/hot/%E6%89%80%E6%9C%89` |
| 百度 | 首页 - 百度热搜 | 分榜 | 16 | 16 | `/baidu/top/homepage` |
| Bangumi 番组计划 | BangumiTV 成员关注动画榜 | 主榜 | 15 | 15 | `/bangumi.tv/anime/followrank` |
| Bangumi 番组计划 | BangumiTV 成员关注游戏榜 | 分榜 | 15 | 15 | `/bangumi.tv/game/followrank` |
| 爆料公社 | 爆料公社熱門動態 | 主榜 | 20 | 20 | `/bc3ts/post/list/2` |
| 哔哩哔哩 | 哔哩哔哩直播-生活·生活杂谈分区-人气直播 | 分榜 | 30 | 30 | `/bilibili/live/area/646/online` |
| 哔哩哔哩 | 手工分区人气视频 | 分榜 | 20 | 20 | `/bilibili/partion/ranking/161/7` |
| 哔哩哔哩 | 电子竞技分区人气视频 | 分榜 | 20 | 20 | `/bilibili/partion/ranking/171/7` |
| 哔哩哔哩 | 宅舞分区人气视频 | 分榜 | 20 | 20 | `/bilibili/partion/ranking/20/7` |
| 哔哩哔哩 | 校园学习分区人气视频 | 分榜 | 20 | 20 | `/bilibili/partion/ranking/208/7` |
| 哔哩哔哩 | 喵星人分区人气视频 | 分榜 | 20 | 20 | `/bilibili/partion/ranking/218/7` |
| 哔哩哔哩 | 哔哩哔哩分区热门视频 | 分榜 | 20 | 20 | `/bilibili/partion/ranking/233/30` |
| 哔哩哔哩 | 篮球分区人气视频 | 分榜 | 20 | 20 | `/bilibili/partion/ranking/235/7` |
| 哔哩哔哩 | 翻唱分区人气视频 | 分榜 | 20 | 20 | `/bilibili/partion/ranking/31/7` |
| Daily.dev | Real-time discussions in the developer community \| daily.dev | 分榜 | 20 | 20 | `/daily/discussed/30` |
| Daily.dev | Most upvoted posts for developers \| daily.dev | 分榜 | 20 | 20 | `/daily/upvoted/7` |
| 豆瓣 | 豆瓣 - 实时热门电影 | 分榜 | 10 | 10 | `/douban/list/movie_real_time_hotest` |
| 豆瓣 | 豆瓣电影分类影视 | 分榜 | 20 | 20 | `/douban/movie/classification` |
| 豆瓣 | 北美票房榜 | 分榜 | 10 | 10 | `/douban/movie/ustop` |
| 豆瓣 | 豆瓣剧集-即将播出 | 分榜 | 10 | 10 | `/douban/tv/coming/hot/10` |
| 豆瓣 | 豆瓣最受欢迎书评 | 分榜 | 20 | 20 | `https://www.douban.com/feed/review/book` |
| 豆瓣 | 豆瓣最受欢迎影评 | 分榜 | 20 | 20 | `https://www.douban.com/feed/review/movie` |
| 豆瓣 | 豆瓣同城北京热门活动 | 分榜 | 50 | 50 | `https://www.douban.com/location/beijing/events/feed/weekly` |
| Hacker News | Hacker News 最佳 | 分榜 | 30 | 30 | `https://hnrss.org/best` |
| はてラボ | はてな匿名ダイアリー - 人気記事アーカイブ | 主榜 | 8 | 8 | `/hatelabo/anonymous_diary/archive` |
| HyperDash | Top Traders | 主榜 | 28 | 28 | `/hyperdash/top-traders` |
| Massachusetts Institute of Technology | OpenCourseWare Most visited courses of the month | 主榜 | 18 | 18 | `/mit/ocw-top` |
| 网易云音乐 | 欧美R&B榜 | 分榜 | 50 | 50 | `/163/music/playlist/12225155968` |
| 网易云音乐 | 潮流风向榜 | 分榜 | 100 | 100 | `/163/music/playlist/13372522766` |
| 网易云音乐 | 网易云全球说唱榜 | 分榜 | 50 | 50 | `/163/music/playlist/14028249541` |
| 网易云音乐 | UK排行榜周榜 | 分榜 | 75 | 75 | `/163/music/playlist/180106` |
| 网易云音乐 | 实时分享榜 | 分榜 | 100 | 100 | `/163/music/playlist/18176153161` |
| 网易云音乐 | 飙升榜 | 分榜 | 99 | 99 | `/163/music/playlist/19723756` |
| 网易云音乐 | 网易云电音榜 | 分榜 | 49 | 49 | `/163/music/playlist/1978921795` |
| 网易云音乐 | KTV唛榜 | 分榜 | 11 | 11 | `/163/music/playlist/21845217` |
| 网易云音乐 | 法国 NRJ Vos Hits 周榜 | 分榜 | 18 | 18 | `/163/music/playlist/27135204` |
| 网易云音乐 | 网易云欧美热歌榜 | 分榜 | 200 | 200 | `/163/music/playlist/2809513713` |
| 网易云音乐 | 网易云欧美新歌榜 | 分榜 | 100 | 100 | `/163/music/playlist/2809577409` |
| 网易云音乐 | 原创榜 | 分榜 | 100 | 100 | `/163/music/playlist/2884035` |
| 网易云音乐 | 网易云ACG游戏榜 | 分榜 | 100 | 100 | `/163/music/playlist/3001795926` |
| 网易云音乐 | 网易云ACG动画榜 | 分榜 | 100 | 100 | `/163/music/playlist/3001835560` |
| 网易云音乐 | 网易云ACG VOCALOID榜 | 分榜 | 100 | 100 | `/163/music/playlist/3001890046` |
| 网易云音乐 | 新歌榜 | 分榜 | 100 | 100 | `/163/music/playlist/3779629` |
| 网易云音乐 | Beatport全球电子舞曲榜 | 分榜 | 96 | 96 | `/163/music/playlist/3812895` |
| 网易云音乐 | 网易云摇滚榜 | 分榜 | 50 | 50 | `/163/music/playlist/5059633707` |
| 网易云音乐 | 网易云国风榜 | 分榜 | 50 | 50 | `/163/music/playlist/5059642708` |
| 网易云音乐 | 网易云日语榜 | 分榜 | 100 | 100 | `/163/music/playlist/5059644681` |
| 网易云音乐 | 网易云民谣榜 | 分榜 | 50 | 50 | `/163/music/playlist/5059661515` |
| 网易云音乐 | 潜力爆款榜 | 分榜 | 200 | 200 | `/163/music/playlist/5338990334` |
| 网易云音乐 | 日本Oricon榜 | 分榜 | 41 | 41 | `/163/music/playlist/60131` |
| 网易云音乐 | 美国Billboard榜 | 分榜 | 82 | 82 | `/163/music/playlist/60198` |
| 网易云音乐 | 听歌识曲榜 | 分榜 | 49 | 49 | `/163/music/playlist/6688069460` |
| 网易云音乐 | 网络热歌榜 | 分榜 | 100 | 100 | `/163/music/playlist/6723173524` |
| 网易云音乐 | 越南语榜 | 分榜 | 50 | 50 | `/163/music/playlist/6732014811` |
| 网易云音乐 | 俄语榜 | 分榜 | 50 | 50 | `/163/music/playlist/6732051320` |
| 网易云音乐 | 中文慢摇DJ榜 | 分榜 | 50 | 50 | `/163/music/playlist/6886768100` |
| 网易云音乐 | 俄罗斯top hit流行音乐榜 | 分榜 | 86 | 86 | `/163/music/playlist/6939992364` |
| 网易云音乐 | 泰语榜 | 分榜 | 50 | 50 | `/163/music/playlist/7095271308` |
| 网易云音乐 | 网易云古典榜 | 分榜 | 100 | 100 | `/163/music/playlist/71384707` |
| 网易云音乐 | 网易云ACG榜 | 分榜 | 100 | 100 | `/163/music/playlist/71385702` |
| 网易云音乐 | BEAT排行榜 | 分榜 | 50 | 50 | `/163/music/playlist/7356827205` |
| 网易云音乐 | 网易云韩语榜 | 分榜 | 100 | 100 | `/163/music/playlist/745956260` |
| 网易云音乐 | LOOK直播歌曲榜 | 分榜 | 48 | 48 | `/163/music/playlist/7603212484` |
| 网易云音乐 | 赏音榜 | 分榜 | 99 | 99 | `/163/music/playlist/7775163417` |
| 网易云音乐 | 乐夏榜 | 分榜 | 20 | 20 | `/163/music/playlist/8661209031` |
| 网易云音乐 | AI歌曲榜 | 分榜 | 50 | 50 | `/163/music/playlist/9651277674` |
| 网易云音乐 | 网易云中文说唱榜 | 分榜 | 50 | 50 | `/163/music/playlist/991319590` |
| Quicker | 受欢迎的动作 - Quicker | 主榜 | 25 | 25 | `/quicker/share/Recommended` |
| 什么值得买 | 周热门-什么值得买好文 | 分榜 | 50 | 50 | `/smzdm/haowen/7` |
| 什么值得买 | 什么值得买好价品类榜-好价品类榜-全部-24小时 | 分榜 | 12 | 12 | `/smzdm/ranking/pinlei/11/24` |
| 什么值得买 | pinlei榜-11-3小时 | 分榜 | 12 | 12 | `/smzdm/ranking/pinlei/11/3` |
| 深圳新闻网 | 排行榜 | 主榜 | 10 | 10 | `/sznews/ranking` |
| 百度贴吧 | 百度贴吧 ‧ 热议榜 | 主榜 | 29 | 29 | `/tophub/Om4ejxvxEN` |
| 理想生活实验室 | 最热 | 主榜 | 10 | 10 | `/toodaylab/hot` |
| V2EX | V2EX-hot | 分榜 | 10 | 10 | `/v2ex/tab/hot` |
| 中文播客榜 | 热门节目 | 主榜 | 50 | 50 | `/xyzrank` |
| 中文播客榜 | 新锐节目 | 分榜 | 12 | 12 | `/xyzrank/hot-episodes-new` |
| 中文播客榜 | 热门播客 | 分榜 | 50 | 50 | `/xyzrank/hot-podcasts` |
| 中文播客榜 | 新锐播客 | 分榜 | 50 | 50 | `/xyzrank/new-podcasts` |
| Zread | 热门项目 | 主榜 | 19 | 19 | `/zread/trending` |

## 原有且仍可筛选的热榜

| 平台 | 主榜 | 其他渠道 |
| --- | --- | --- |
| 一亩三分地 | 一亩三分地 - 热门帖子 | — |
| 36氪 | 36氪 - 24小时热榜 | — |
| 51CTO | 推荐 | — |
| 百度 | 热搜榜 - 百度热搜 | — |
| Best of JS | Monthly Rankings | — |
| 哔哩哔哩 | 热门 | 热搜、B站每周必看 |
| 中国研究生招生信息网 | 考研热点新闻 | — |
| 财联社 | 热门文章排行榜 | — |
| CNBC | US Top News and Analysis | International: Top News And Analysis |
| 博客园 | 10 天推荐排行榜 | — |
| 酷安 | 今日热门 | 收藏榜-周榜 |
| Daily.dev | Popular posts on daily.dev | — |
| DEV Community | Trending Guides | dev.to top (week) |
| 懂球帝 | 懂球帝头条 | — |
| 豆瓣 | 豆瓣热门图书-全部 | 豆瓣热门图书-虚构类、豆瓣同城-热门活动-108296、浏览发现、一周口碑电影榜、华语口碑剧集榜 |
| 逛丢 | 一小时风云榜 | — |
| Hacker News | Hacker News | — |
| HelloGitHub | HelloGitHub - 编程语言排行榜 | — |
| 香港 01 | 热门 | — |
| HotUKDeals | hottest | — |
| 虎嗅 | 24 小时 | — |
| 网猴线报 | 一周热门线报 - 网猴线报 | — |
| 爱范儿 | 快讯 | — |
| 南方周末 | 热门文章 | — |
| IT之家 | IT之家-24 小时最热 | IT之家-7 天最热、IT之家 - 「喜加一」最新动态 |
| 简书 | 首页 | — |
| 集思录 | 集思录 - 热门\|当天 | — |
| Josh W Comeau | Popular Content | — |
| 稀土掘金 | 主榜维护中 | 掘金本周最热、掘金前端本周最热 |
| MIT 科技评论 | MIT 科技评论 - 本周热榜 | — |
| 米游社 | 崩坏 3 公告 | 崩坏：星穹铁道公告 |
| 快科技 | 快科技 - 24小时最热 | — |
| 网易云音乐 | 热歌榜 | — |
| NL Times | NL Times -- Top Stories | — |
| 牛客 | 热议话题 | — |
| 纽约时报 | NYT > Top Stories | — |
| Plurk | Hotlinks | — |
| PubMed | Trending page - PubMed | — |
| 腾讯网 | 月票榜 - 腾讯动漫 | — |
| Readhub | Readhub - AI 与科技资讯热点追踪 - 热门话题 | — |
| Reuters | World News \| Latest Top Stories \| Reuters | — |
| 什么值得买 | 今日热门-什么值得买好文 | — |
| 证券时报网 | 财经要闻频道,今日要闻，炒股消息，股市重大消息-证券时报要闻栏目 | — |
| Taiwan FactCheck Center | 〈每週謠言TOP10 〉彙整頁面 - 台灣事實查核中心 | — |
| The Movie Database | Popular TV Shows — TMDB | — |
| 澎湃新闻 | 澎湃新闻 - 澎湃热榜 | — |
| V2EX | V2EX-最热主题 | V2EX 分享 |
| 挖贝网 | 热门推荐 | — |
| 华尔街见闻 | 华尔街见闻 - 最热文章 | — |
| 微信公众号 | 微信 ‧ 24h热文榜 | — |
| 微博 | 微博热搜榜 | — |
| 微信读书 | 飙升榜 | 微信读书 - Top50热搜榜、微信读书 - Top50新书榜 |
| 人人都是产品经理 | 日榜 | 热门文章 - 周榜 - 人人都是产品经理 |
| 雪球 | 热帖 | — |
| 游戏打折情报 | Steam 热门游戏历史低价-游戏打折情报 | 中文热门游戏折扣合集-游戏打折情报 |
| 知乎 | 知乎热榜 | 知乎日报、知乎想法热榜 |

## 开发库维护中的已标渠道

| 平台 | 渠道 | 位置 | 路由 |
| --- | --- | --- | --- |
| 爱思想 | 爱思想 - 一周文章点击排行 | 主榜 | `/aisixiang/ranking/1/7` |
| 百度 | 电视剧榜 | 分榜 | `/baidu/top/teleplay` |
| 哔哩哔哩 | 全站排行榜 | 分榜 | `/bilibili/ranking` |
| 格隆汇 | 最热文章 - 日排行 - 格隆汇 | 主榜 | `/gelonghui/hot-article` |
| GitHub | Trending | 主榜 | `/github/trending/daily/any` |
| 稀土掘金 | 热门文章 | 主榜 | `/juejin/trending/all/daily` |
| 靠谱新闻 | 靠谱新闻 | 主榜 | `/kaopu/news` |
| 米游社 | 原神公告 | 分榜 | `/mihoyo/bbs/official/2/1/30` |
| 前瞻网 | 前瞻经济学人 - 月排行 | 主榜 | `/qianzhan/analyst/rank` |

## 其他候选的处理

| 情况 | 渠道及依据 |
| --- | --- |
| 同一榜单的别名 | 36 氪 24 小时热榜、快科技 24 小时最热、澎湃热榜、Hacker News 首页的默认路由和显式路由各自返回相同的条目和顺序。Daily.dev 点赞榜默认周期与 7 日完全一致，使用显式 7 日路由。 |
| 请求未成功，保留订阅 | 豆瓣两个小组最热、品葱热门和 B 站全站榜备用路由返回 503。LINUX DO 热门话题超时，Yahoo 最多浏览返回 429，Gordon 热门文章返回 403。 |
| 标题容易误判 | 全球华语音乐排行榜、中国歌曲排行榜和中国相声榜提供按期更新的节目。猫眼正在热映提供上映信息。普通头条、个人收藏、定制关键词搜索、榜单汇总文章不作为独立排名快照。 |
| 公开展示范围 | 受限来源以及内容分级尚不明确的成人向或混合图片榜单保留原订阅设置。 |

渠道 ID 和关注关系沿用原记录。平台与渠道的可见数量按当次开发库状态统计，升级步骤见[热点管理模块功能设计方案](../../热点管理模块功能设计方案.md#61-脚本顺序)。
