### Verso 界面本地化（简体中文）
### 如需添加新语言，请复制 `en.ftl` 至 `crates/verso/locales/<code>.ftl`，
### 将 `locale-name` 设为该语言自称，并翻译其余词条。
### 详见仓库根目录的 TRANSLATING.md。

## Locale Metadata

locale-name = 简体中文
# 整数与小数部分之间的分隔符：6.1 MB。
decimal-separator = .

## Common Actions & Switches

action-cancel = 取消
action-done = 完成
action-ok = 确定
action-reset-default = 恢复默认
action-save = 保存
common-cancel = 取消
common-cancelling = 正在取消…
common-close = 关闭
common-details = 详情
common-ok = 确定
common-try-again = 重试
switch-off = 关闭
switch-on = 开启

## Shared Formatting: Months & Dates

month-short-1 = 1月
month-short-2 = 2月
month-short-3 = 3月
month-short-4 = 4月
month-short-5 = 5月
month-short-6 = 6月
month-short-7 = 7月
month-short-8 = 8月
month-short-9 = 9月
month-short-10 = 10月
month-short-11 = 11月
month-short-12 = 12月
month-long-1 = 1月
month-long-2 = 2月
month-long-3 = 3月
month-long-4 = 4月
month-long-5 = 5月
month-long-6 = 6月
month-long-7 = 7月
month-long-8 = 8月
month-long-9 = 9月
month-long-10 = 10月
month-long-11 = 11月
month-long-12 = 12月
# 完整日期中的月份形式：2026年5月5日。
month-genitive-1 = 1月
month-genitive-2 = 2月
month-genitive-3 = 3月
month-genitive-4 = 4月
month-genitive-5 = 5月
month-genitive-6 = 6月
month-genitive-7 = 7月
month-genitive-8 = 8月
month-genitive-9 = 9月
month-genitive-10 = 10月
month-genitive-11 = 11月
month-genitive-12 = 12月
date-release = { $year }年{ $month }{ $day }日
clock-date = { $year }年{ $month }{ $day }日
clock-date-short = { $month }{ $day }日
# 阅读状态栏中的 12 小时制时钟；$time 为时分（2:41）。
clock-am = 上午 { $time }
clock-pm = 下午 { $time }
clock-since-today = 今天 { $time }
clock-since-yesterday = 昨天 { $time }
clock-since-month-day = { $month }{ $day }日
clock-since-date = { $year }年{ $month }{ $day }日
clock-ago-today = 今天
clock-ago-yesterday = 昨天
clock-ago-days =
    { $count ->
       *[other] { $count } 天前
    }

## Shared Formatting: Durations, Sizes & Domain Labels

duration-under-min = < 1 分
duration-min = { $minutes } 分钟
duration-hours = { $hours } 小时
duration-hours-min = { $hours }时{ $minutes }分
size-gb = { $value } GB
size-mb = { $value } MB
book-series-number = { $series } · 第 { $number } 册
browse-folders = 文件夹
browse-all-books = 全部书籍
browse-authors = 作者
browse-series = 系列
browse-genres = 分类
browse-status = 状态
browse-count-folders =
    { $count ->
       *[other] { $count } 个文件夹
    }
browse-count-books =
    { $count ->
       *[other] { $count } 本书
    }
browse-count-authors =
    { $count ->
       *[other] { $count } 位作者
    }
browse-count-series =
    { $count ->
       *[other] { $count } 个系列
    }
browse-count-genres =
    { $count ->
       *[other] { $count } 个分类
    }
browse-count-groups =
    { $count ->
       *[other] { $count } 个分组
    }
status-reading = 在读
status-unread = 未读
status-finished = 已读完
status-did-not-finish = 已弃读
library-unknown-author = 未知作者
library-standalones = 独立书籍
library-count-standalones =
    { $count ->
       *[other] { $count } 本独立书籍
    }
library-language-unknown = 未知
library-language-detected = { $language }（自动识别）
library-language-detected-tagged = { $language }（自动识别；标注为 { $tagged }）
language-name-af = 南非荷兰语
language-name-ak = 阿肯语
language-name-sq = 阿尔巴尼亚语
language-name-am = 阿姆哈拉语
language-name-ar = 阿拉伯语
language-name-hy = 亚美尼亚语
language-name-az = 阿塞拜疆语
language-name-eu = 巴斯克语
language-name-be = 白俄罗斯语
language-name-bn = 孟加拉语
language-name-bs = 波斯尼亚语
language-name-br = 布列塔尼语
language-name-bg = 保加利亚语
language-name-my = 缅甸语
language-name-ca = 加泰罗尼亚语
language-name-zh = 中文
language-name-hr = 克罗地亚语
language-name-cs = 捷克语
language-name-da = 丹麦语
language-name-nl = 荷兰语
language-name-en = 英语
language-name-eo = 世界语
language-name-et = 爱沙尼亚语
language-name-fo = 法罗语
language-name-fi = 芬兰语
language-name-fr = 法语
language-name-fy = 弗里斯兰语
language-name-gl = 加利西亚语
language-name-ka = 格鲁吉亚语
language-name-de = 德语
language-name-el = 希腊语
language-name-gu = 古吉拉特语
language-name-he = 希伯来语
language-name-hi = 印地语
language-name-hu = 匈牙利语
language-name-is = 冰岛语
language-name-id = 印度尼西亚语
language-name-ga = 爱尔兰语
language-name-it = 意大利语
language-name-ja = 日语
language-name-jv = 爪哇语
language-name-kn = 卡纳达语
language-name-kk = 哈萨克语
language-name-km = 高棉语
language-name-ko = 韩语
language-name-ky = 吉尔吉斯语
language-name-lo = 老挝语
language-name-la = 拉丁语
language-name-lv = 拉脱维亚语
language-name-lt = 立陶宛语
language-name-lb = 卢森堡语
language-name-mk = 马其顿语
language-name-ms = 马来语
language-name-ml = 马拉雅拉姆语
language-name-mt = 马耳他语
language-name-mr = 马拉地语
language-name-mn = 蒙古语
language-name-ne = 尼泊尔语
language-name-no = 挪威语
language-name-nb = 书面挪威语
language-name-nn = 新挪威语
language-name-oc = 奥克语
language-name-or = 奥里亚语
language-name-fa = 波斯语
language-name-pl = 波兰语
language-name-pt = 葡萄牙语
language-name-pa = 旁遮普语
language-name-ro = 罗马尼亚语
language-name-ru = 俄语
language-name-gd = 苏格兰盖尔语
language-name-sr = 塞尔维亚语
language-name-sn = 绍纳语
language-name-si = 僧伽罗语
language-name-sk = 斯洛伐克语
language-name-sl = 斯洛文尼亚语
language-name-es = 西班牙语
language-name-sw = 斯瓦希里语
language-name-sv = 瑞典语
language-name-tl = 他加禄语
language-name-tg = 塔吉克语
language-name-ta = 泰米尔语
language-name-tt = 鞑靼语
language-name-te = 泰卢固语
language-name-th = 泰语
language-name-tr = 土耳其语
language-name-tk = 土库曼语
language-name-uk = 乌克兰语
language-name-ur = 乌尔都语
language-name-uz = 乌兹别克语
language-name-vi = 越南语
language-name-cy = 威尔士语
language-name-yi = 意第绪语
language-name-zu = 祖鲁语
sort-title = 书名
sort-author = 作者
sort-series = 系列
sort-recently-read = 最近阅读
sort-recently-added = 最近添加
bar-item-chapter-title = 章节名
bar-item-chapter-pages-left = 章节名与本章剩余页数
bar-item-book-title = 书名
bar-item-author = 作者
bar-item-pages-left = 本章剩余页数
bar-item-page-in-chapter = 本章页码
bar-item-time-left-chapter = 本章剩余时间
bar-item-percent = 百分比
bar-item-page-total = 当前页 / 总页数
bar-item-book-page = 书籍页码
bar-item-time-left-book = 全书剩余时间
bar-item-clock-24 = 时钟（24 小时制）
bar-item-clock-12 = 时钟（12 小时制）
bar-item-battery = 电量
reader-bar-pages-left =
    { $count ->
       *[other] 剩 { $count } 页
    }
# 紧跟在“章节名与本章剩余页数”后的剩余页数，保持简短。
reader-bar-chapter-pages-left =
    { $count ->
       *[other] 剩 { $count } 页
    }
reader-bar-time-left-chapter = 本章剩 { $time }
reader-bar-time-left-book = 全书剩 { $time }
annotation-style-highlight = 高亮
annotation-style-underline = 下划线
annotation-style-strikethrough = 删除线
color-yellow = 黄色
color-orange = 橙色
color-blue = 蓝色
color-pink = 粉色
color-green = 绿色
auto-rotate-off = 关闭
auto-rotate-portrait = 竖屏
auto-rotate-landscape = 横屏
auto-rotate-all = 全部方向

## Shared Formatting: Errors (Updates, Dictionaries, Sync, Network, SSH)

update-err-wifi-off = Wi-Fi 未开启，请先开启后再检查。
update-err-not-connected = Wi-Fi 尚未连接到网络。
update-err-no-connection = 无法连接 Wi-Fi，请检查附近是否有已保存的网络。
update-err-timeout = 更新服务器响应超时。
update-err-unreachable = 无法连接更新服务器，请检查网络是否畅通。
update-err-tls = 无法建立安全连接，请检查 { $device } 的日期和时间。
update-err-not-found = 更新服务器上未找到可用版本。
update-err-http-status = 更新服务器出错（错误 { $code }）。
update-err-too-large = 更新服务器返回的文件超出预期大小。
update-err-insecure = 更新地址不是安全的 HTTPS 连接。
update-err-fetch-other = 无法下载版本信息。
update-err-no-keys = 此构建不包含发布密钥，无法检查更新。
update-err-needs-newer = 此版本需要更新的 Verso 才能安装，请手动安装。
update-err-manifest = 版本信息已损坏。
update-err-unsigned = 该版本未经 Verso 签名，已忽略。
update-err-stale = 服务器提供的版本比之前更旧，已忽略。
update-err-unread = 无法读取 Verso 的更新记录，请稍后重试。
update-err-unknown = 上次检查失败。
update-status-checking = 正在检查…
# $error 为 update-err-* 句子之一；$tried 与 $checked 为 clock-since-* 时间。
update-status-error-tried = { $tried } 尝试检查：{ $error }
update-status-error-checked = { $error } 上次检查：{ $checked }。
update-status-error-tried-checked = { $tried } 尝试检查：{ $error } 上次检查：{ $checked }。
update-status-available = 有新版本 Verso { $version }（下载大小 { $size }）。
update-status-available-checked = 有新版本 Verso { $version }（下载大小 { $size }）。上次检查：{ $checked }。
update-status-available-skipped = 有新版本 Verso { $version }（下载大小 { $size }），已跳过此版本。
update-status-available-skipped-checked = 有新版本 Verso { $version }（下载大小 { $size }），已跳过此版本。上次检查：{ $checked }。
update-status-from-file = 可从 { $device } 上的文件安装 Verso { $version }。
update-status-from-file-blocked = { $device } 上已有 Verso { $version }，但还缺少所需文件，暂无法安装。
update-status-up-to-date = 已是最新版本。上次检查：{ $checked }。
update-status-never-checked = 尚未检查。
update-dl-title-wifi-off = Wi-Fi 未开启
update-dl-title-not-connected = Wi-Fi 未连接
update-dl-title-no-connection = 无法连接 Wi-Fi
update-dl-title-tls = 无法建立安全连接
update-dl-title-server = 无法连接更新服务器
update-dl-title-verification = 更新校验失败
update-dl-title-refused = 无法安装此更新
update-dl-title-unread = 无法读取更新记录
update-dl-title-low-battery = 电量过低
update-dl-title-no-space = 存储空间不足
update-dl-title-up-to-date = 已是最新版本
update-dl-title-newer = 已有更新版本发布
update-dl-title-update-first = 请先更新 Verso
update-dl-title-already-installed = 已安装
update-dl-title-unavailable = 暂不可用
update-dl-title-already-removed = 已移除
update-dl-title-stopped = 下载已中断
update-dl-title-save = 无法保存更新
update-dl-title-cancelled = 更新已取消
update-dl-err-wifi-off = 请前往“设置 → Wi-Fi 与传书”开启 Wi-Fi 后重试。
update-dl-err-not-connected = Wi-Fi 已开启，但尚未连入网络，请稍后重试。
update-dl-err-manifest = 版本信息已损坏，未下载任何内容，请稍后重试。
update-dl-err-unsigned = 该版本未经 Verso 签名，未下载任何内容。
update-dl-err-low-battery = 当前电量为 { $percent }%。请充电至 { $min }% 或接通电源后再更新。
update-dl-err-no-space = 更新需要在 { $device } 上腾出 { $size } 空间，请删除部分书籍后重试。
update-dl-err-disk-full = 下载期间 { $device } 存储空间已满，请删除部分书籍后重试。
update-dl-err-up-to-date = Verso 已是最新版本。
update-dl-err-release-changed = 期间已发布 Verso { $version }，请重新更新以获取。
update-dl-err-module-update-first = 此下载项需要最新版 Verso，请先更新 Verso 后重试。
update-dl-err-module-installed = 此下载项已安装。
update-dl-err-module-unknown = 此下载项已不再提供。
update-dl-err-not-installed = 此下载项未安装。
update-dl-err-network = 下载已中断，请重试以继续下载。
update-dl-err-damaged = 下载的更新包已损坏，未做任何更改，请稍后重试。
update-dl-err-storage = 无法将更新保存到 { $device } 的存储中。
update-dl-err-cancelled = 更新已取消。
update-dl-title-part-damaged = 复制的文件已损坏
update-dl-title-files-changed = 文件已变动
update-dl-title-blocked = 缺少所需文件
update-dl-err-part-damaged = { $file } 已损坏，未做任何更改，请重新复制。
update-dl-err-files-changed = 文件已更改或被移除，请重新复制到 { $device }。
update-dl-err-blocked = 请先将 { $files } 复制到更新包同级目录下。
dict-dl-err-not-found = 服务器上未找到词典列表。
dict-dl-err-http-status = 词典服务器出错（错误 { $code }）。
dict-dl-err-unreachable = 无法连接词典服务器，请检查网络是否畅通。
dict-dl-err-catalog-newer = 词典列表需要更新版本的 Verso。
dict-dl-err-catalog-damaged = 词典列表已损坏。
dict-dl-err-catalog-unsigned = 词典列表未经 Verso 签名，已忽略。
dict-dl-err-stale = 服务器返回的词典列表版本过旧，已忽略。
dict-dl-err-not-offered = 此词典已不再提供。
dict-dl-err-update-verso = 此词典需要 Verso { $version } 或更高版本。
dict-dl-err-low-battery = 当前电量为 { $percent }%，请充电至 { $min }% 或接通电源。
dict-dl-err-no-space = 需要 { $needed } 可用空间，当前仅剩 { $free }。请先删除部分书籍或词典。
dict-dl-err-disk-full = 存储空间已满，请腾出空间后重试。
dict-dl-err-download = 下载已中断，请重试以从断点继续。
dict-dl-err-damaged = 下载文件已损坏，未进行安装，请重试。
dict-dl-err-storage = 无法保存词典：{ $error }
dict-dl-err-not-installed = 此词典未安装。
dict-dl-err-cancelled = 已取消。
sync-err-unauthorized = 用户名或密码错误
sync-err-forbidden = 服务器拒绝访问
sync-err-too-many-requests = 服务器繁忙
sync-err-status = 服务器返回错误 { $code }
sync-err-network = 无法连接服务器：{ $error }
sync-err-unreadable = 无法读取服务器响应
sync-err-not-sync-server = 该地址有响应，但不是同步服务器，请检查地址
sync-err-conflict = 另一台设备上有更新的阅读进度
sync-err-not-kept = 服务器未保存阅读进度，请检查地址和用户名
sync-err-off = 进度同步已关闭
sync-err-no-login = 尚未设置服务器登录信息
sync-err-storage = 无法读取已保存的同步状态
sync-addr-spaces = 地址中不能包含空格
sync-addr-scheme = 地址必须以 https:// 或 http:// 开头
translate-key-too-long = API 密钥过长。
translate-key-invalid = 这看起来不是有效的 DeepL API 密钥。
net-err-wifi-off = 无法关闭 Wi-Fi
net-err-wifi-on = 无法开启 Wi-Fi
net-err-bluetooth-switch = 无法切换蓝牙状态
net-err-bluetooth-on = 无法开启蓝牙
net-err-bluetooth-off = 无法关闭蓝牙
net-err-wifi-ssh = 无法切换 Wi-Fi 或 SSH
net-err-ssh-stop-wifi-on = 无法停止 SSH，Wi-Fi 仍保持开启。
net-err-ssh-start = 无法启动 SSH
net-err-ssh-stop = 无法停止 SSH
ssh-not-installed = 未安装（缺少 { $path }）
ssh-no-keys = 无 SSH 密钥：请将公钥添加到 { $path }

## App Shell, Prompts, Sleep, Reports & Screenshots

exit-title = 退出 Verso？
exit-button = 退出
exit-message = 将返回 { $device } 主界面。
exit-ssh-title = SSH 仍在运行
exit-ssh-message = 关闭 Verso 后 SSH 仍会继续运行。你可以先停止它以断开远程连接，或直接退出并保持运行。
exit-ssh-stopping = 正在停止 SSH…
exit-stop-and-exit = 停止并退出
exit-stop-ssh-failed = 无法停止 SSH，请重试或直接选择“退出”。
exit-dictionary-busy = 正在保存词典设置，请稍后再试。
usb-title = 已连接 USB
usb-message =
    { $device ->
        [Kindle] 充电期间仍可在 Verso 中继续阅读。如需从电脑传书，请退出 Verso。
       *[other] 充电期间仍可在 Verso 中继续阅读。如需连接电脑传书，请退出至 { $device }。
    }
usb-exit-button =
    { $device ->
        [Kindle] 退出以连接电脑
       *[other] 退出至 { $device }
    }
usb-keep-reading = 继续阅读
sleep-refused-downloading = 下载更新期间无法休眠
sleep-refused-kept-awake = 开启“保持唤醒”时无法休眠
sleep-refused-failed = 无法使 { $device } 进入休眠
report-saved = 报告已保存：{ $name }
report-failed = 无法生成问题报告
report-sheet-title = 问题报告已保存
report-sheet-saved =
    已保存至：
    { $path }

    请通过“Wi-Fi 传书 → 文件 → 报告”（或 USB 连接）复制该文件，并在反馈问题时附上。书名信息已自动移除。
screenshot-countdown =
    { $count ->
       *[other] { $count } 秒后截屏 — 点击取消
    }
screenshot-still-saving = 仍在保存上一张截屏
screenshot-save-failed = 无法保存截屏
screenshot-saved = 截屏已保存：{ $name }
screenshot-no-space = 存储空间不足，无法截屏
screenshot-frozen = Verso 正在重启，无法保存截屏
toast-save-auto-rotate-failed = 无法保存自动旋转设置
toast-save-auto-brightness-failed = 无法保存自动亮度设置
toast-auto-brightness-refused = Kindle 拒绝开启自动亮度
toast-save-dark-mode-failed = 无法保存深色模式设置
toast-save-page-animation-failed = 无法保存翻页动画设置
toast-save-page-buttons-failed = 无法保存翻页键设置
toast-save-orientation-failed = 无法保存屏幕方向设置
toast-creating-report = 正在生成问题报告…
toast-sync-setup-first = 请先在设置中配置进度同步
toast-syncing = 正在同步…
toast-synced = 已同步
untested-title = 尚未在此 { $device } 上测试
untested-message = Verso 尚未在 { $model } 上完成测试。如发现异常，请前往“设置 → 帮助 → 生成问题报告”。
developer-title = 开发者
developer-keep-awake = 保持唤醒
developer-keep-awake-note = 在 { $device } 重启前不会自动休眠。期间电源键和休眠保护套均不生效。
developer-keep-awake-error = 无法更改“保持唤醒”设置

## Top Drawer & Rotation

tile-bluetooth = 蓝牙翻页
tile-dark-mode = 深色模式
tile-orientation = 屏幕方向
tile-refresh = 刷新
tile-transfer = Wi-Fi 传书
tile-transfer-short = 传书
tile-calibre = Calibre
tile-settings = 设置
tile-sleep = 休眠
tile-exit = 退出
tile-report = 报告
tile-page-animation = 翻页动画
tile-swap-page-buttons = 反转翻页键
tile-sync = 进度同步
tile-screenshot = 截屏
tile-about = 关于
drawer-turning-on = 开启中…
drawer-turning-off = 关闭中…
drawer-auto = 自动
drawer-on = 开启
drawer-off = 关闭
drawer-checking = 检测中…
drawer-unknown = 未知
drawer-starting = 启动中…
drawer-stopping = 停止中…
drawer-unavailable = 不可用
drawer-locked = 已锁定
drawer-clear-screen = 清除残影
drawer-web-app = 网页端
drawer-books-files = 书籍与文件
drawer-calibre-sub = 获取书籍
drawer-all-options = 全部选项
drawer-now = 立即
drawer-to-device = 返回 { $device }
drawer-problem-report = 问题报告
drawer-ram-cpu = 内存与 CPU
drawer-tile-animation = 翻页动画
drawer-tile-swap-keys = 反转按键
drawer-tile-sync = 同步
drawer-in-seconds = { $seconds } 秒后
drawer-wifi-off = Wi-Fi 已关闭
drawer-waiting-wifi = 等待 Wi-Fi…
drawer-light = 亮度
drawer-auto-brightness = 自动
drawer-warmth = 色温
drawer-rotation = 旋转
drawer-problems = 问题
orientation-portrait = 竖屏
orientation-landscape = 横屏
orientation-flipped = 倒置
orientation-upside-down = 上下倒置
orientation-left = 左侧
orientation-landscape-left = 左横屏
orientation-portrait-flipped = 竖屏倒置
orientation-landscape-flipped = 横屏倒置
rotation-tap-top = 点击希望朝上的一侧。
rotation-auto-rotate = 自动旋转
keyboard-search = 搜索
pager-counter = { $current } / { $total }

## Contents, Footnote & Page View

# 无法排版的注释、简介或更新说明；$error 为技术错误信息。
paged-text-error = 无法排版此文本：{ $error }
contents-title = 目录
contents-leave-notes-out = 进度不计入注释
contents-loading = 正在加载目录…
contents-empty = 本书没有目录
contents-count-in = 计入阅读进度
contents-leave-out = 不计入阅读进度
contents-page-position = 第 { $label } 页
footnote-title = 注释
footnote-title-numbered = 注释 { $label }
footnote-go-to = 跳转到注释
footnote-empty = 此注释没有正文。
page-view-title = 页面视图
page-view-view = 视图
page-view-crop = 裁切白边
page-view-contrast = 对比度
page-view-page = 整页
page-view-width = 适宽
page-view-columns = 分栏
page-view-grid = 网格
page-view-panels = 分格
page-view-direction = 从右到左

## Folders, Folder Choice, Dictionary Folders & KOReader Import

folder-storage = { $device } 存储
folder-add-action = 添加此文件夹
folder-use-instead = 改用此文件夹
folder-overridden = 书库文件夹已由 VERSO_BOOKS 指定。
folder-library-add-note = 此文件夹及其子文件夹中的书籍将显示在书库中。
folder-library-narrow-note = 书库将仅显示此文件夹，不再包含 { $outer }。
folder-library-already = 此文件夹已在书库中。
folder-added = 已添加 { $name }
folder-library-uses = 书库现已改用 { $name }
folder-save-library-error = 无法保存书库文件夹
folder-picker-title = 添加文件夹
folder-open-error = 无法打开此文件夹。
folder-up-to = 返回 { $folder }
folder-no-subfolders = 无子文件夹
folder-choice-no-books = 此 { $device } 上尚无书籍。Verso 支持 EPUB、PDF、FB2、TXT、漫画和 Markdown，不支持亚马逊的 AZW3、KFX 或 MOBI 格式。可通过 Wi-Fi 从电脑或手机传书。
folder-choice-loose-cap = { $device } 根目录散落了 1,000+ 本未放入文件夹的书籍，Verso 不会扫描这些文件。请通过 USB 或“Wi-Fi 传书 → 文件”将它们移入文件夹。
folder-choice-loose =
    { $count ->
       *[other] { $device } 根目录散落了 { $count } 本未放入文件夹的书籍，Verso 不会扫描这些文件。请通过 USB 或“Wi-Fi 传书 → 文件”将它们移入文件夹。
    }
folder-choice-zero-books = 无书籍
folder-choice-cap-books = 1,000+ 本书
folder-choice-books-count =
    { $count ->
       *[other] { $count } 本书
    }
folder-choice-koreader-home = KOReader 主目录
folder-choice-looking = 正在 { $device } 上查找书籍…
folder-choice-inside-chosen = 已包含在所选的 { $folder } 中
folder-choice-keep-one = 请至少保留一个文件夹
dict-folder-verso-always = 这是 Verso 默认词典文件夹，始终包含在内。
dict-folder-already = 已以“{ $name }”添加到词典文件夹。
dict-folder-max = Verso 最多可搜索 { $max } 个文件夹，请先移除一个。
dict-folder-search-note = Verso 将在此文件夹及其子文件夹中搜索 StarDict 词典。
dict-folder-already-simple = 已在词典文件夹中。
dict-folder-save-error = 无法保存词典文件夹
dict-folders-title = 词典文件夹
dict-folders-add-koreader = 添加 KOReader 文件夹
dict-folders-rescan = 重新扫描
dict-folders-downloads = 已下载
dict-folders-zero = 无词典
dict-folders-count =
    { $count ->
       *[other] { $count } 部词典
    }
dict-folders-not-installed = 未安装
dict-folders-not-found = 未找到
dict-folders-unreadable = 部分文件无法读取 · { $count }
dict-folders-limit = 文件过多 · { $count }
dict-folders-always-included = 始终包含 · { $status }
dict-folders-limit-detail = Verso 在此处停止了扫描，可能遗漏了部分词典。
dict-folders-verso-detail = Verso 始终会搜索自有目录。你可以将 StarDict 词典复制到此目录或其任意子文件夹中。
dict-folders-downloads-detail = 通过“获取词典”下载的词典会安装在此处，如需移除请在“获取词典”中操作。
dict-folders-list-heading = 词典列表：
dict-folders-config-error = 无法读取词典文件夹设置，当前仅搜索 Verso 默认文件夹。添加文件夹将覆盖原有设置。{ $error }
dict-folders-note = Verso 会搜索以下文件夹及其子文件夹。移除文件夹不会删除任何文件。点击文件夹可查看详情。
dict-folder-removed = 已移除 { $name }
ko-import-title = 从 KOReader 导入
ko-import-action = 导入
ko-import-read-failed = 无法读取 KOReader 数据。
ko-import-failed = 无法从 KOReader 导入。
ko-import-save-failed =
    { $imported }，但随后保存失败：{ $error }。

    请重新运行导入以完成剩余部分。
ko-import-scanning = 正在读取 KOReader 数据…
ko-import-scanning-progress = 正在读取 KOReader 数据… { $done } / { $total }
ko-import-importing-progress = 正在导入阅读进度… { $done } / { $total }
ko-import-importing-highlights = 正在导入高亮… { $done } / { $total }
ko-import-done-none = 未从 KOReader 导入任何内容
ko-import-done-progress =
    { $count ->
       *[other] 已从 KOReader 导入 { $count } 本书的阅读进度
    }
ko-import-done-highlights =
    { $count ->
       *[other] 已从 KOReader 导入 { $count } 本书的高亮
    }
ko-import-done-both =
    { $progress ->
       *[other] 已从 KOReader 导入 { $progress } 本书的阅读进度和 { $highlights } 本书的高亮
    }
ko-import-partial-progress =
    { $total ->
       *[other] 已导入 { $done } / { $total } 本书的阅读进度
    }
ko-import-partial-highlights =
    { $highlights-total ->
       *[other] 已导入 { $highlights-done } / { $highlights-total } 本书的高亮
    }
ko-import-partial-both =
    { $total ->
       *[other] 已导入 { $done } / { $total } 本书的阅读进度
    }及{ $highlights-total ->
       *[other] { $highlights-done } / { $highlights-total } 本书的高亮
    }
ko-import-empty = 未找到 KOReader 的阅读进度或高亮。
ko-import-empty-note = KOReader 会将每本书的进度和高亮保存在书籍旁的 .sdr 文件夹中。
ko-import-found-progress =
    { $count ->
       *[other] 找到 { $count } 本书的 KOReader 阅读进度：
    }
ko-import-not-started =
    { $count ->
       *[other] { "    " }{ $count } 本在 Verso 中尚未开始阅读
    }
ko-import-newer-ko =
    { $count ->
       *[other] { "    " }{ $count } 本在 KOReader 中进度更新
    }
ko-import-newer-verso =
    { $count ->
       *[other] { "    " }{ $count } 本在 Verso 中进度更新（已保留）
    }
ko-import-up-to-date =
    { $count ->
       *[other] { "    " }{ $count } 本已是最新进度
    }
ko-import-open-skipped =
    { $count ->
       *[other] { "    " }{ $count } 本正在阅读器中打开（已跳过）
    }
ko-import-finished-only =
    { $count ->
       *[other] { "    " }{ $count } 本标记为已读完
    }
ko-import-dnf-only =
    { $count ->
       *[other] { "    " }{ $count } 本标记为已弃读
    }
ko-import-finished-and-dnf = { "    " }{ $finished } 本标记为已读完，{ $dnf } 本已弃读
ko-import-hl-count =
    { $count ->
       *[other] { $count } 条高亮
    }
ko-import-note-count =
    { $count ->
       *[other] { $count } 条笔记
    }
ko-import-bm-count =
    { $count ->
       *[other] { $count } 个书签
    }
ko-import-with-highlights =
    { $books ->
       *[other] { $books } 本书有新高亮：{ $kinds }
    }
ko-import-unreadable =
    { $count ->
       *[other] 无法读取 { $count } 本书：{ $names }
    }
ko-import-unreadable-more =
    { $count ->
       *[other] 无法读取 { $count } 本书：{ $names } 及其他 { $more } 本
    }
ko-import-note-up-to-date = 无需导入：Verso 已包含全部数据。
ko-import-note-one-way = 仅单向导入，不会修改 KOReader 的文件。

## Updates, Rollback & What's New

update-blocked = 请正常启动 Verso 以安装更新。
update-action = 更新
update-later = 稍后
update-skip = 跳过此版本
update-no-notes = 此版本暂无更新说明。
update-meta-line = 下载大小 { $size } · 发布于 { $date }
update-meta-two-lines =
    下载大小 { $size }
    发布于 { $date }
update-meta-file-line = 来自 { $device } 上的文件 · 发布于 { $date }
update-meta-file-two-lines =
    来自 { $device } 上的文件
    发布于 { $date }
update-file-parts = 同时安装：{ $names }
update-file-blocked = 请先将 { $files } 复制到 zip 同级目录，或在“下载”中移除该下载项。
update-whats-new = 更新内容
update-title = 更新
downloads-title = 下载
update-installing-module = 正在安装 { $name }
update-removing-module = 正在移除 { $name }
update-waiting-check = 正在等待更新检查完成…
update-refused-title = 无法重启
update-refused-body = Verso 无法保存阅读状态，因此未关闭。更新包已下载，重试即可安装。
update-preparing = 正在准备…
update-downloading-progress = 正在下载… { $done } / { $total }
update-checking-files = 正在校验已下载的文件…
update-updating = 正在更新…
update-restarting = 正在重启…
update-restarts-soon = Verso 即将自动重启。
update-to-version = 更新至 { $version }
update-note-unchanged = 未做任何更改：当前仍安装 Verso { $version }。
update-note-kept = 你的书籍、设置和阅读进度均会保留。
update-note-restarts = 下载完成后 Verso 将自动重启。你的书籍、设置和阅读进度均会保留。
go-back-title = 回退至 Verso { $version }？
go-back-confirm = 回退
go-back-message = Verso 将重启并切换至 { $previous }，且不再推送 { $current }。你的书籍、设置和阅读进度均会保留。
go-back-going = 正在回退…
rollback-reason-exit = 启动时异常退出（错误码 { $code }）。
rollback-reason-abort = 启动时发生内部错误而中止。
rollback-reason-signal = 启动时崩溃（信号 { $signal }）。
rollback-reason-hang = 两分钟内未能打开。
rollback-reason-interrupted = 启动时连续中断两次（例如发生重启）。
rollback-reason-install = 无法就位安装文件。
rollback-reason-other = 启动器返回原因：“{ $reason }”。
rollback-new-version = 新版本
rollback-previous-version = 上一版本
rollback-download-undone = 已撤销下载更改
rollback-module-requested = 已按你的要求撤销下载项更改。当前版本仍为 { $version }。
rollback-module-failed = 更改下载项后 Verso 未能启动，已自动撤销更改。当前版本仍为 { $version }。
rollback-title-previous = 已回退至上一版本
rollback-title-version = 已回退至 Verso { $version }
rollback-summary-requested = Verso 已按你的要求回退至 { $version }。
rollback-summary-failed = { $from } 未能启动，Verso 已回退至 { $to }。
rollback-wont-offer-again = 之后不会再推送 { $version }。
whats-new-from = 来自 Verso { $version }
whats-new-updated-title = 已更新至 Verso { $version }
whats-new-title = Verso { $version } 更新内容

## Settings: Top-Level, Pages & Shared

settings-title = 设置
settings-search-placeholder = 搜索设置
settings-no-match = 无匹配的设置项
settings-save-failed = 无法保存{ $what }
settings-summary-lookup = 翻译：{ $translate }
settings-summary-help = 初始引导、问题报告与关于
settings-summary-about = 型号、内存、存储与 CPU
settings-page-about = 关于此 { $device }
settings-page-reading = 阅读
settings-page-display = 显示
settings-page-library = 书库
settings-page-lookup = 词典与翻译
settings-page-wifi = Wi-Fi 与传书
settings-page-updates = 更新与下载
settings-page-help = 帮助
settings-page-advanced = 高级
settings-page-dark-mode = 深色模式
settings-page-sleep-screen = 休眠画面
settings-page-sleep-options = 图片
settings-page-sleep-picture = 休眠图片
settings-page-language = 语言
settings-page-translate = 翻译
settings-page-library-folders = 书库文件夹
settings-page-home = 首页
settings-page-home-card = 继续阅读
settings-page-covers = 封面
settings-page-progress-bars = 进度条
settings-page-top-drawer = 顶部面板
settings-page-keyboard-layouts = 键盘布局
settings-page-text = 文字
settings-page-page-layout = 页面版式
settings-page-pages = 页面
settings-page-tap-zones = 触控区
settings-page-highlights = 高亮
settings-page-text-files = 文本文件
settings-page-interface = 界面
settings-page-interface-font = 界面字体
settings-page-progress-sync = 进度同步
settings-page-sync-server = 服务器
settings-page-sync-options = 同步选项
settings-page-refresh = 全局刷新
settings-page-catalogs = 在线书库
settings-page-catalog-one = 在线书库
settings-page-catalog-folder = 书籍保存至
settings-page-calibre = Calibre
settings-page-calibre-folder = 书籍发送至
settings-page-catalog-preset = 在线书库预设
settings-short-lookup = 词典
settings-short-updates = 更新
settings-short-about = 关于
settings-short-keyboard-layouts = 键盘布局
settings-short-sync-options = 同步选项
settings-kw-display = 屏幕, 显示, 方向, 旋转, 刷新
settings-kw-library = 书籍, 位置, 文件夹, 书库
settings-kw-lookup = 查词, 释义, 词典, 翻译
settings-kw-wifi = 无线, 网络, 传书, 传输, wifi
settings-kw-updates = 版本, 升级, 更新
settings-kw-help = 支持, 故障, 反馈, 报告, 帮助
settings-kw-dark-mode = 夜间, 反色, 深色, 暗色
settings-kw-sleep-screen = 屏保, 壁纸, 封面, 休眠, 待机
settings-kw-sleep-options = 屏保, 壁纸, 顺序, 适应, 背景, 图片, 随机, 指定
settings-kw-sleep-picture = 屏保, 壁纸, 图片, 照片, 图像, 指定, 固定, 单张
settings-kw-language = 语言, 中文, 英文, 界面, language
settings-kw-translate = deepl, google, 谷歌, 翻译
settings-kw-top-drawer = 磁贴, 快捷设置, 快捷开关, 面板, 顶部面板
settings-kw-home = 最近, 统计, 阅读统计, 开始阅读, 首页
settings-kw-home-card = 继续阅读, 卡片, 栏位, 行数, 简介, 系列
settings-kw-covers = 缩略图, 角标, 拉伸, 宽高比, 边距, 封面
settings-kw-progress-bars = 阅读, 百分比, 圆点, 进度条
settings-kw-keyboard-layouts = 打字, 输入, 语言, 键盘, 布局
settings-kw-text = 字体, 字号, 字重, 粗细, 加粗, 行距, 词距, 字深, 对比度, 浓淡, 墨色, 对齐, 两端对齐, 段落, 段距, 缩进, 断字, 书籍样式, css, 排版
settings-kw-page-layout = 边距, 顶栏, 底栏, 页眉, 页脚, 进度线, 章节标记, 状态栏, 双页, 横屏, 横向
settings-kw-pages = 页码, 书页, 出版商, 真实页码, 编号, 脚注, 尾注, 注释
settings-kw-tap-zones = 触控, 翻页, 左手, 对半, 书签, rtl, 阿拉伯语, 希伯来语, 从右到左
settings-kw-highlights = 下划线, 删除线, 高亮, 划线
settings-kw-text-files = txt, 纯文本, 文本文件, readme
settings-kw-interface = 外观, 语言, 界面
settings-kw-interface-font = 字体, 界面, 菜单, ui, inter
settings-kw-progress-sync = 同步, 进度, bookorbit, koreader, crosspoint, 服务器, kosync, 位置
settings-kw-sync-server = 同步, bookorbit, koreader, crosspoint, kosync, 地址, 登录, 密码, 详情, 书名, 元数据
settings-kw-sync-options = 同步, 打开, 唤醒, 间隔, wi-fi, wifi, 电量, 匹配
settings-kw-refresh = 残影, 闪烁, 刷新, 全局刷新, 墨水屏, e-ink
settings-kw-catalogs = opds, calibre, 在线书库, 书目, 下载书籍
settings-kw-catalog-one = opds, 在线书库, 书目
settings-kw-catalog-folder = 下载, 书籍保存位置, 文件夹
settings-kw-calibre = calibre, 无线设备, 发送到设备, 电脑, 传书
settings-kw-calibre-folder = calibre, 书籍保存位置, 文件夹
settings-kw-catalog-preset = 预设, calibre, kavita, komga
settings-kw-about = 设备, 系统, 型号, 内存, ram, 存储, cpu, 固件, 运行时间, 监控, 版本
settings-what-auto-rotate = 自动旋转设置
settings-what-auto-wifi = 自动 Wi-Fi 设置
settings-what-corner-tap = 右上角书签设置
settings-what-reading-mark = 阅读标记设置
settings-what-dark-mode = 深色模式设置
settings-what-deepl-key = DeepL API 密钥
settings-what-drawer-tiles = 顶部面板磁贴
settings-what-exit-confirm = 退出确认设置
settings-what-folder-previews = 文件夹预览设置
settings-what-hanging = 标点悬挂设置
settings-what-highlight-colour = 高亮颜色
settings-what-highlight-style = 高亮样式
settings-what-home = 首页设置
settings-what-home-card = “继续阅读”卡片设置
settings-what-interface-font = 界面字体
settings-what-keyboard-layouts = 键盘布局
settings-what-kindle-store = Kindle 商店设置
settings-what-koreader = KOReader 进度设置
settings-what-language = 语言
settings-what-notes-progress = 注释进度设置
settings-what-orientation = 屏幕方向
settings-what-page-animation = 翻页动画设置
settings-what-page-buttons = 翻页键设置
settings-what-double-tap = 双击翻页设置
settings-what-page-layout = 页面版式
settings-what-page-chars = 每页字符数
settings-what-page-numbers = 页码设置
settings-what-page-refresh = 书籍全局刷新设置
settings-what-screen-refresh = 菜单全局刷新设置
settings-what-progress-bars = 进度条设置
settings-what-progress-sync = 进度同步设置
settings-what-provider = 翻译服务商
settings-what-rtl-turns = RTL 翻页设置
settings-what-series-numbers = 系列编号设置
settings-what-format-tags = 格式标签设置
settings-what-settings = 设置
settings-what-skip-hidden = 跳过隐藏章节设置
settings-what-sleep-screen = 休眠画面设置
settings-what-store-books = 商店书籍设置
settings-what-stretch-covers = 封面拉伸设置
settings-what-sync-address = 同步地址
settings-what-sync-options = 同步选项
settings-what-sync-password = 同步密码
settings-what-sync-server = 同步服务器
settings-what-sync-username = 同步用户名
settings-what-tap-zones = 触控区设置
settings-what-transfer-code = 传书验证码设置
settings-what-text = 文字设置
settings-what-text-files = 文本文件设置
settings-what-prelayout = 后台预排版设置
settings-what-text-shaping = 文字塑形设置
settings-what-font-hinting = 字体微调设置
settings-what-update-checks = 更新检查设置

## Settings: About

about-note-off = 打开页面时读取一次数据。
about-note-3s = 每 3 秒重新读取一次，读数包含采样本身的开销。
about-interval-3s = 3 秒
about-model = 型号
about-firmware = 固件
about-uptime = 运行时间
about-ip-address = IP 地址
about-not-connected = 未连接
about-ram-pair = { $avail } / { $total } MB
about-ram-pair-est = { $avail } / { $total } MB（估算）
about-ram-free-total = 可用 / 总内存
about-verso-ram = Verso 内存占用
about-storage-free-total = 可用 / 总存储
about-system-cpu = 系统 CPU
about-verso-cpu = Verso CPU
about-load = 负载
about-mib = { $value } MB
about-with-share = { $value } · { $percent }%
about-uptime-under-min = <1 分钟
about-uptime-min = { $minutes } 分钟
about-uptime-hours-min = { $hours } 小时 { $minutes } 分
about-uptime-days-hours = { $days } 天 { $hours } 小时
about-storage-gb = { $free } / { $total } GB
about-storage-mb = { $free } / { $total } MB
about-device = 设备
about-resources = 资源
about-auto-refresh = 自动刷新
about-refresh = 刷新
about-refresh-search = 刷新系统信息
about-kw-device = 型号, 固件, 版本, 运行时间, ip, 地址, 网络
about-kw-resources = 内存, ram, 存储, cpu, 负载
about-kw-interval = 实时, 间隔, 频率, 刷新
about-kw-refresh = 更新, 重新读取, 刷新

## Settings: Advanced

advanced-shaping-full = 完整
advanced-shaping-light = 轻量
advanced-shaping-full-note = 启用 HarfBuzz 连字（如“fi”、“Th”），完整支持阿拉伯语、印地语等复杂文字，但排版最慢。
advanced-shaping-light-note = 启用 HarfBuzz 字距调整，不含连字；排版提速 10–30%，阿拉伯语、希伯来语等复杂文字会自动使用完整模式。此为默认选项。
advanced-shaping-freetype-note = 最精简的塑形方式，排版速度约为完整模式的三倍，但无连字，字距与断字效果可能略粗糙。
advanced-summary-shaping = { $shaping }文字塑形
advanced-summary-hanging = 标点悬挂
advanced-summary-confirm-exit = 退出确认
advanced-summary-kindle-store-kept = 保持 Kindle 商店运行
advanced-summary-developer = 开发者模式
advanced-shaping = 文字塑形
advanced-hanging = 标点悬挂
advanced-hanging-note = 行尾标点可轻微悬出至页边距区域。
advanced-next-book = 以上两项将于下次打开书籍时生效。
advanced-prelayout = 后台预排版
advanced-prelayout-auto = 自动
advanced-prelayout-charging = 仅充电时
advanced-prelayout-note = 空闲时预先排版书籍，加快开书速度。
advanced-kw-prelayout = 电量, 充电, 预排版, 缓存, 性能
advanced-confirm-exit = 退出前确认
advanced-confirm-exit-note = 关闭 Verso 前进行确认，并在 SSH 运行时询问是否一并停止。
advanced-kindle-store = 停止 Kindle 商店
advanced-kindle-store-note = Verso 运行时可释放约 10 MB 内存，将于下次启动 Verso 时生效。
advanced-developer = 开发者
advanced-kw-shaping = 连字, 文字塑形, 字体, harfbuzz, freetype
advanced-kw-hanging = 排版, 边距, 标点悬挂
advanced-kw-confirm-exit = 退出, 关闭, ssh
advanced-kw-kindle-store = 内存, ram, amazon, 商店, 服务
advanced-kw-developer = 调试, 开发者, debug

## Settings: Dark Mode & Display & Interface

dark-preset-fewer-flashes = 减少闪烁
dark-preset-fewer-flashes-note = 深色模式下永不闪烁，但翻页与图片处会逐渐累积残影。
dark-preset-balanced = 均衡
dark-preset-balanced-note = 闪烁频率与浅色模式一致，图片仅局部刷新变动区域。此为默认选项。
dark-preset-less-ghosting = 减少残影
dark-preset-less-ghosting-note = 每 12 页、章节开头及图片处均全局刷新，残影最少。
dark-preset-custom = 自定义
dark-preset-custom-note = 当前为自定义组合，点击任一预设即可重置。
dark-use = 启用深色模式
dark-preset = 预设
dark-preset-search = 深色模式预设
dark-full-refresh = 全局刷新
dark-refresh-as-light = 同浅色
dark-refresh-every-6 = 每 6 页
dark-refresh-every-12 = 每 12 页
dark-refresh-every-24 = 每 24 页
dark-refresh-never = 从不
dark-full-refresh-search = 深色模式全局刷新
dark-chapter-flash = 章节开头刷新
dark-chapter-flash-search = 深色模式章节开头刷新
dark-pictures = 图片与封面
dark-pictures-no-flash = 不闪烁
dark-pictures-changed = 变动区域
dark-pictures-full = 全局闪烁
dark-pictures-search = 深色模式图片与封面
dark-kw-use = 夜间, 深色, 暗色
dark-kw-refresh = 残影, 闪烁, 刷新
dark-kw-pictures = 闪烁, 图片, 封面
display-auto-rotate-portrait = 竖屏自动旋转
display-auto-rotate-landscape = 横屏自动旋转
display-summary-no-refresh = 不全局刷新
display-summary-refresh-every-page = 每页全局刷新
display-summary-refresh-every-pages =
    { $count ->
       *[other] 每 { $count } 页全局刷新
    }
display-summary-dark = 深色模式
display-orientation = 屏幕方向
display-auto-rotate-note = 竖屏与横屏保持各自形态，仅上下 180° 翻转。
display-refresh-every-page = 每页
display-full-refresh-note = 清除屏幕残影。章节开头与图片始终会全局刷新。
refresh-pages = 书籍页面
refresh-pages-search = 书籍页面全局刷新
refresh-screens = 菜单与书库
refresh-screens-search = 菜单与书库全局刷新
refresh-screens-note = 每次打开或关闭页面以及列表翻页均计一次。书库封面本身已会刷新。
refresh-every-screen = 每屏
refresh-every-3 = 每 3 屏
refresh-summary-screens =
    { $count ->
        [1] 每屏刷新菜单
       *[other] 每 { $count } 屏刷新菜单
    }
display-page-animation = 翻页动画
display-page-animation-note = 翻页时以横向滑动过渡。
display-hinting = 字体内置微调
display-hinting-note = 使用字体设计师内置的微调（Hinting）信息渲染字形。
display-kw-hinting = 清晰, 锐利, 像素, 网格, 字形, 微调, hinting
display-kw-orientation = 旋转, 横屏, 竖屏, 方向
display-kw-auto-rotate = 传感器, 方向, 竖屏, 横屏, 锁定, 自动旋转
display-kw-flash = 残影, 闪烁, 刷新
display-kw-animation = 翻页动画, 动画, 滑动, 翻页
interface-font-not-found = 未找到 { $font }，已改用 Inter
interface-page-sub = 字体、深色模式、顶部面板、键盘布局与语言
interface-kw-keyboard = 语言, 输入, 打字, 键盘
keyboard-kw-layout = 键盘, 布局, 语言
keyboard-layouts-note = 启用多种布局后，可按键盘上的地球键切换。

## Settings: Drawer, Help, Library, Lookup & Text Files

drawer-tile-wifi-note = 开启或关闭 Wi-Fi
drawer-tile-bluetooth-note = 开启或关闭蓝牙翻页器
drawer-tile-ssh-note = 通过 Wi-Fi 进行开发者访问
drawer-tile-dark-note = 开启或关闭深色模式
drawer-tile-orientation-note = 旋转屏幕方向
drawer-tile-refresh-note = 清除屏幕残影
drawer-tile-transfer-note = 通过浏览器传书与管理文件
drawer-tile-calibre-note = 从电脑上的 Calibre 接收书籍
drawer-tile-settings-note = 所有设置选项
drawer-tile-sleep-note = 与按电源键相同
drawer-tile-exit-note = 返回 { $device } 主界面
drawer-tile-report-note = 保存问题报告
drawer-tile-page-animation-note = 开启或关闭翻页动画
drawer-tile-swap-buttons-note = 对调翻页键方向
drawer-tile-sync-note = 立即同步阅读进度
drawer-tile-screenshot-note =
    { $count ->
       *[other] 点击后延迟 { $count } 秒截屏
    }
drawer-tile-about-note = 设备、内存、存储与 CPU
drawer-tiles-count =
    { $count ->
       *[other] { $count } 个磁贴
    }
drawer-shown-count = { $shown } / { $max }
drawer-shown = 已显示
drawer-more-tiles = 更多磁贴
drawer-always-last = 始终置底
drawer-full = 最多显示 12 个磁贴，请先关闭一个。
help-create-report = 生成问题报告
help-creating-report = 正在生成报告…
help-open-guide = 用户指南
help-open-guide-note = 当前版本的 Verso 使用手册，涵盖安装、阅读、书库、词典与设置（英文）。
help-kw-guide = 手册, 指南, 说明, 教程
help-run-setup = 重新运行初始引导
help-run-setup-note = 再次进入首次启动向导：书库文件夹、翻页方式、页面样式与 KOReader 导入。
help-create-report-note = 生成包含版本、设置与近期日志的文本文件用于反馈问题，不含书名信息。
help-kw-setup = 首次, 引导, 欢迎, 向导
help-kw-report = 故障, 日志, 反馈, 支持, bug
# The user guide's title in the reader. The guide is in English, so this one is never translated.
user-guide-title = Verso User Guide
library-preview-stack = 堆叠
library-preview-latest = 最近
library-preview-icon = 图标
library-preview-covers-note = 四宫格显示封面，最近阅读的排在最前。
library-preview-stack-note = 三张封面堆叠显示，最近阅读的在最前。
library-preview-latest-note = 显示最近阅读书籍的封面。
library-preview-icon-note = 显示文件夹图标与书籍数量。
library-folders-note = Verso 会显示以下已启用文件夹及其子文件夹中的 EPUB、PDF、FB2、漫画、Markdown 与文本书籍。关闭某个文件夹仍会在 { $device } 上保留其书籍与阅读进度。
library-folders-count =
    { $count ->
       *[other] { $count } 个文件夹
    }
library-store-books = 商店书籍
library-store-books-folder = 商店书籍
library-store-books-note =
    { $count ->
       *[other] 已隐藏 { $count } 本受 DRM 保护的书籍。
    }
library-covers-grids = 封面网格
library-covers-stacked = 堆叠封面
library-covers-latest = 最新封面
library-covers-icons = 文件夹图标
library-summary-grids = 封面网格
library-summary-stacked = 堆叠封面
library-summary-latest = 最新封面
library-summary-icons = 文件夹图标
library-covers-stretched = 拉伸填充
library-covers-series = 系列编号
library-covers-formats = 格式标签
library-koreader-import = KOReader 导入
library-kw-folders = 书籍, 位置, 添加文件夹, 书库
library-kw-text-files = txt, 纯文本, 文本文件
library-kw-store-books = kobo, kepub, drm, 保护, 隐藏, 商店
library-kw-home = 最近, 统计, 阅读统计, 首页
library-kw-covers = 缩略图, 角标, 拉伸, 宽高比, 边距, 封面
library-kw-koreader = 进度, 位置, koreader, 导入
library-kw-calibre = calibre, 无线设备, 发送到设备, 传书
library-reset-stats = 重置阅读统计
library-reset-stats-note = 删除每本书的阅读时长、页数与阅读记录，保留读完日期。
library-reset-stats-title = 重置所有阅读统计？
library-reset-stats-message = 所有书籍的阅读时长、页数和阅读记录，以及连续阅读天数与日历均会被删除。读完日期和每日目标将保留。此操作无法撤销。
library-kw-reset-stats = 统计, 阅读时长, 连续阅读, 清除, 删除, 重置
catalog-none = 无
catalog-count-one = 1 个在线书库
catalog-count =
    { $count ->
       *[other] { $count } 个在线书库
    }
catalog-add = 添加在线书库
catalog-empty-note = 添加在线书库后，即可通过 Wi-Fi 直接在本机下载书籍。
catalog-save-to = 书籍保存至
catalog-folder-default = 书籍最多的文件夹
catalog-folder-default-row = 书籍最多的文件夹
catalog-folder-auto = 内置默认
catalog-preset = 预设
catalog-preset-other = 其他
catalog-name = 名称
catalog-address = 地址
catalog-username = 用户名
catalog-password = 密码
catalog-login = 登录信息
catalog-test-connection = 测试连接
catalog-test-idle = 检查地址与登录信息，不会下载书籍。
catalog-testing = 正在测试连接…
catalog-test-ok = 连接成功：地址与登录信息有效。
catalog-test-error = { $error }。
catalog-test-login = 用户名或密码错误
catalog-test-forbidden = 服务器拒绝访问此在线书库
catalog-test-not-a-catalog = 此地址不是 OPDS 在线书库
catalog-test-unreachable = 无法连接此地址的服务器。
catalog-connected-toast = 连接成功：地址与登录信息有效。
catalog-enter-password = 输入密码
catalog-not-set = 未设置
catalog-remove = 移除
catalog-remove-title = 移除在线书库？
catalog-remove-message = 移除“{ $name }”？已下载的书籍仍会保留在书库中。此操作无法撤销。
catalog-removed-elsewhere = 此在线书库已在别处被移除。
catalog-save-failed = 无法保存在线书库
catalog-http-warning = 此在线书库未加密：你的登录信息可能在网络中被读取。
catalog-kw-open = opds, calibre, 在线书库, 下载书籍
catalog-kw-add = 添加在线书库, 新建书库, opds
catalog-kw-save-to = 下载文件夹, 书籍保存位置
catalog-kw-preset = calibre, calibre-web, cops, kavita, komga, gutenberg, standard ebooks
catalog-kw-name = 书库名称, 名称
catalog-kw-address = opds, url, 网址, 服务器地址
catalog-kw-login = 用户名, 密码, 登录, 账号
catalog-kw-test = 检查连接, 测试连接
catalog-kw-remove = 删除书库, 移除在线书库
catalog-kw-folder = 下载文件夹, 保存位置
catalog-kw-folder-default = 自动文件夹, 默认文件夹
settings-what-catalog-folder = 书籍下载位置
settings-what-calibre-address = Calibre 地址
settings-what-calibre-password = Calibre 密码
settings-what-calibre-folder = Calibre 传书位置
catalog-prev = 上一页
catalog-next = 下一页
catalog-loading = 加载中…
catalog-truncated = 仅显示前 { $limit } 项；服务器中还有更多内容
catalog-search-failed = 无法获取此在线书库的搜索结果
catalog-search-placeholder = 搜索此在线书库
catalog-download = 下载
catalog-download-format = 下载 { $format }
catalog-sample = 试读
catalog-not-available = Verso 暂不支持
catalog-in-library = 已在书库中
catalog-book-gone = 此书已不在书库中
catalog-state-waiting = 等待中
catalog-state-preparing = 准备中…
catalog-state-downloading = 下载中 { $percent }%
catalog-state-finishing = 正在完成…
catalog-state-downloaded = 已下载
catalog-sheet-error = { $error }
catalog-err-login = 用户名或密码错误
catalog-err-wifi-off = 请开启 Wi-Fi 以下载此书
catalog-err-not-connected = 正在连接 Wi-Fi…
catalog-err-no-connection = 无法连接 Wi-Fi
catalog-err-unreachable = 无法连接到在线书库
catalog-err-timeout = 在线书库响应超时
catalog-err-busy = 在线书库繁忙，请稍后重试
catalog-err-status = 服务器返回 { $code }
catalog-err-forbidden = 服务器拒绝了此下载
catalog-err-not-found = 该在线书库中已无此书
catalog-err-too-large = 此书体积过大，无法下载
catalog-err-space = { $device } 存储空间不足
catalog-err-unreadable = 无法读取已下载的书籍
catalog-err-live-edited = 在线数据已变更，请重新尝试下载
catalog-err-unsupported = Verso 无法读取此格式
catalog-err-unknown-catalog = 此在线书库已不再保存
catalog-err-disk = 无法保存此书
catalog-web-invalid = 请检查名称、地址和登录信息后重试。
catalog-web-not-found = 此在线书库已不再保存
catalog-web-save-failed = 无法保存在线书库。
home-recent-books-summary = 最近阅读
home-reading-stats-summary = 阅读统计
home-continue-only = 仅显示“继续阅读”
home-card-hint = 点击各栏位选择要显示的内容。部分详情会在打开书籍一次后显示。
home-item-series = 系列
home-item-synopsis = 简介
home-card-sample-title = 海边夏日
home-card-sample-author = 艾达·洛夫莱斯
home-card-sample-series = 大海三部曲
home-card-sample-chapter = 冬日海港
home-card-sample-synopsis = 一段关于水畔夏日的静谧往事，以及那些每年都会重返此处的人们。
home-recent-books = 最近阅读
home-recent-books-note = 显示最近打开的书籍；若暂无在读书籍，则显示未读书籍。
home-reading-stats = 阅读统计
home-reading-stats-note = 在首页底部显示“阅读统计”卡片。关闭后仍会继续记录阅读时长。
home-kw-recent = 开始阅读, 书架, 封面, 最近阅读
home-kw-stats = 统计, 时长, 连续阅读, 卡片
covers-folder-previews = 文件夹预览
covers-stretch = 拉伸封面以填满
covers-stretch-note = 填满封面框，不留白边。
covers-series-badges = 封面显示系列编号
covers-series-badges-note = 来自每本书的系列元数据。
covers-kw-previews = 缩略图, 预览
covers-kw-stretch = 宽高比, 边距, 边框, 适应, 拉伸
covers-kw-series = 角标, 系列, 编号
covers-format-tags = 显示书籍格式标签
covers-format-tags-note = 在封面与列表视图中显示 PDF、CBZ、FB2 等格式标签；最常见的 EPUB 不显示。
covers-kw-formats = pdf, epub, cbz, fb2, 文件类型, 扩展名, 角标, 格式
progress-style-solid = 实线
progress-style-dotted = 点线
progress-by-length = 按篇幅长度
progress-style = 样式
progress-style-search = 进度条样式
progress-length = 进度条长度随书长变化
progress-length-note = 篇幅越长的书，进度条越长。
progress-kw-style = 阅读, 百分比, 圆点, 进度条
progress-kw-length = 大小, 长度, 页数
folders-add = 添加文件夹
lookup-dictionaries = 词典
lookup-page-sub = 词典、获取词典与翻译
lookup-dictionaries-sub = StarDict 词典集、顺序与文件夹
lookup-get-dictionaries = 获取词典
lookup-get-dictionaries-sub = 可免费下载的词典
lookup-kw-dictionaries = stardict, 查词, 释义, 单词, 语言, 字号, 词典
lookup-kw-get-dictionaries = 下载, 安装, 维基词典, wiktionary, 同义词典
text-files-any-size = 不限大小
text-files-over-kb = 大于 { $kb } KB
text-files-min-heading = 最小体积（KB）
text-files-min-placeholder = 体积（KB）
text-files-range-error = 请输入 0 到 100,000
text-files-show = 显示文本文件
text-files-kb = { $kb } KB
text-files-min-size = 最小体积
text-files-note = Verso 仅列出不小于此体积的 .txt 文件。名为 README、LICENSE 等的文件始终隐藏。设为 0 则显示所有大小。
text-files-kw-show = txt, 纯文本, 文本文件
text-files-kw-min = txt, kb, 小文件, 体积, readme

## Settings: Reading, Page Layout, Text, Tap Zones, Highlights

page-layout-top-bottom = 顶栏与底栏
page-layout-top = 顶栏
page-layout-bottom = 底栏
page-layout-progress-only = 仅进度线
page-layout-none = 无顶底栏
zones-standard = 标准
zones-left-handed = 左手
zones-halves = 对半
zones-standard-note = 点击左侧返回上一页，点击其他区域前往下一页。
zones-left-handed-note = 点击右侧返回上一页，点击其他区域前往下一页。
zones-halves-note = 点击左半屏返回上一页，点击右半屏前往下一页。
zones-swipe-tail = 左右滑动也可翻页，点击屏幕中央打开阅读菜单。
zones-rtl-turned-off = 已关闭 RTL 翻页
zones-summary-corner = 已关闭右上角书签
zones-summary-mark = 已关闭阅读标记
zones-label = 触控区
zones-corner = 点击右上角添加书签
zones-reading-mark = 长按侧边页边距标记行
zones-rtl = RTL 书籍反转翻页方向
zones-rtl-note = 在阿拉伯语、希伯来语等从右到左的书籍中，点击、滑动、翻页动画、进度条与菜单滑块均改为从右向左。
zones-kw-label = 触控, 翻页, 左手, 触控区
zones-kw-corner = 书签, 移除书签, 右上角
zones-kw-reading-mark = 阅读标记, 圆点, 读到哪, 标记行
zones-kw-rtl = rtl, 阿拉伯语, 希伯来语, 从右到左, 方向
tap-zone-back = 上一页
tap-zone-next = 下一页
tap-zone-menu = 菜单
pages-screen = 屏幕页码
pages-book = 书籍页码
pages-summary-notes-out = 进度不含注释
pages-summary-notes-skipped = 跳过注释
pages-numbers = 页码
pages-numbers-note = 用于目录、阅读菜单、高亮列表与搜索结果。若书籍包含出版商页码，则“书籍页码”采用出版商页码。
pages-hide-notes = 将注释排除在进度外
pages-hide-notes-note = 适用于带注释标记的书籍；也可在目录中为单本书单独设置。
pages-skip-hidden = 翻页时跳过隐藏章节
pages-skip-hidden-note = 从正文翻页时自动跳过已排除在进度外的注释章节。
pages-chars = 每页字符数
pages-chars-note = 当书籍不含出版商页码时，用于生成页码的每页字符数。
pages-kw-chars = 生成页码, 字符数, 书籍页码, 固定页码
pages-kw-numbers = 书籍页码, 出版商, 真实页码, 页码
pages-kw-hide-notes = 脚注, 尾注, 隐藏, 非线性, 百分比, 注释
pages-kw-skip-hidden = 脚注, 尾注, 注释, 非线性, 翻页, 跳过
reading-summary-zones = { $zone }触控区
reading-summary-font = { $font } { $size } pt
reading-summary-koreader = 检查 KOReader
reading-summary-sync = 进度同步
reading-swap-buttons = 对调翻页键
reading-swap-buttons-note = 两个翻页键方向互换。
reading-double-tap = 双击机身翻页
reading-double-tap-note = 双击 Kindle 背面或边框即可翻至下一页。
reading-koreader = 检查 KOReader 进度
reading-koreader-note = 打开书籍时，若检测到 KOReader 有更新的进度，提示同步。
reading-kw-sync = bookorbit, 服务器, 进度, 位置, 同步
reading-kw-swap = 反转, 对调, 按键, 翻页键
reading-kw-double-tap = 轻敲, 双击, 背面, 边框, 手势, 下一页
reading-kw-koreader = 同步, 进度, 位置, koreader
highlights-style = 样式
highlights-colour = 颜色
highlights-note-colour = 点击“高亮”时将按此样式和颜色保存新高亮。在某条高亮的详情中，或长按“高亮”切换样式或颜色时，此处也会同步更新。
highlights-note-mono = 点击“高亮”时将按此样式保存新高亮。在某条高亮的详情中，或长按“高亮”切换样式时，此处也会同步更新。
highlights-kw-style = 下划线, 删除线, 样式, 高亮
highlights-kw-colour = 颜色, 色彩, color
text-summary = { $font } · { $size } pt
text-applies-all-books = 应用于所有书籍
text-sample-1 = 晨光微熹，海面平阔而淡白，一列海鸥在港湾防波堤上空缓缓盘旋。
text-sample-2 = 她将信纸对折两次，夹进书页之中，趁着晨雾尚未散去，沿着悬崖小径启程。

## Settings: Sleep Screen

sleep-show-book-cover = 书籍封面
sleep-show-pictures = 图片
sleep-show-cover-while-reading = 阅读时显示封面
sleep-order-shuffle = 随机
sleep-order-in-order = 顺序
sleep-order-selected = 指定
sleep-fit-fill = 填满
sleep-fit-fit = 适应
sleep-bg-transparent = 透明
sleep-bg-white = 白色
sleep-bg-black = 黑色
sleep-cover-note = 显示正在阅读或最近阅读书籍的封面。若要使用自定义图片，请选择“图片”。
sleep-summary-cover-fill = 封面填满
sleep-summary-cover-on-white = 白色背景
sleep-folder-note = 通过 USB 将 PNG 或 JPEG 图片放入 verso/sleep，或在“Wi-Fi 传书 → 文件 → 休眠图片”中上传。
sleep-subfolders-note = 不会读取 verso/sleep 子文件夹中的图片。
sleep-show = 显示内容
sleep-show-search = 休眠画面显示内容
sleep-cover-fill = 封面填满屏幕
sleep-cover-fill-search = 休眠封面填满屏幕
sleep-cover-background = 封面背景
sleep-cover-background-search = 休眠封面背景
sleep-order = 顺序
sleep-order-search = 休眠图片顺序
sleep-picture = 图片
sleep-none = 无
# $folder is sleep-folder-note.
sleep-picture-empty = 暂无可用图片。{ $folder }
sleep-fit = 缩放方式
sleep-fit-search = 休眠图片缩放方式
sleep-background = 背景
sleep-background-search = 休眠图片背景
sleep-background-note = 显示在图片透明区域及“适应”模式留白处。选择“透明”将保留休眠前的画面。
# $folder is sleep-folder-note.
sleep-pictures-note =
    { $ready ->
        [0] 暂无可用图片：将改为显示书籍封面
       *[other] 已有 { $ready } 张可用图片
    }。{ $folder }
sleep-pictures-note-skipped =
    { $ready ->
        [0] 暂无可用图片：将改为显示书籍封面
       *[other] 已有 { $ready } 张可用图片
    }，已跳过 { $skipped } 张。{ $folder }
sleep-kw-show = 屏保, 壁纸, 封面, 图片, 休眠
sleep-kw-cover-fill = 屏保, 裁剪, 缩放, 留白, 适应, 填满
sleep-kw-cover-background = 屏保, 白色, 黑色, 背景, 留白
sleep-kw-order = 屏保, 随机, 顺序, 单张, 固定, 指定
sleep-kw-fit = 屏保, 裁剪, 缩放, 适应
sleep-kw-background = 屏保, 透明, 叠加, 白色, 黑色, 背景

## Settings: Translate, Updates, Wi-Fi & Progress Sync

translate-summary-deepl-tier = DeepL（{ $tier }）
translate-summary-deepl-no-key = DeepL（未设密钥）
translate-note-google = Google 翻译无需配置，开箱即用。
translate-note-google-with-key = 当前使用 Google 翻译。已保存的 DeepL { $tier } 密钥仍会保留，切回即可使用。
translate-note-deepl-with-key = 当前使用已保存的 DeepL { $tier } API 密钥。DeepL 不支持的语种会自动回退至 Google 翻译。
translate-note-deepl-no-key = 尚未保存 DeepL API 密钥——添加前暂用 Google 翻译。可在“Wi-Fi 传书 → 翻译”中粘贴。
translate-enter-key = 输入 DeepL API 密钥
translate-deepl-key = DeepL API 密钥
translate-type-key = 输入密钥
translate-key-saved = 已保存 DeepL API 密钥
translate-enter-api-key = 请输入 API 密钥
translate-provider = 翻译服务
translate-provider-search = 翻译服务商
translate-remove-key = 移除密钥
translate-remove-key-search = 移除 DeepL 密钥
translate-wifi-transfer = Wi-Fi 传书
translate-key-removed = 已移除 DeepL API 密钥
translate-kw-provider = deepl, google, 谷歌, 翻译
translate-kw-key = token, 密钥, api
translate-kw-transfer = 粘贴, 密钥, 传书
updates-summary-available = 有新版本 Verso { $version }
updates-summary-auto = 自动检查
updates-summary-manual = 手动检查
updates-button = 更新
updates-card-download = 下载大小 { $size }
updates-card-download-skipped = 下载大小 { $size } · 已跳过
updates-card-download-checked = 下载大小 { $size } · { $when }检查
updates-card-from-file = 已就绪，可从 { $device } 本地文件安装
updates-card-from-file-blocked = 文件已在 { $device } 上，等待更多文件
updates-refused-older = { $name } 适用于更旧版本的 Verso。
updates-refused-not-release = { $name } 不是 0.6.0 或更高版本的 Verso 发布压缩包。
updates-refused-needs-newer = { $name } 需要更新版本的 Verso。
updates-refused-not-signed = { $name } 未经 Verso 签名，已忽略。
updates-refused-damaged = { $name } 已损坏。
updates-dev-on = 开发者模式已开启
updates-dev-off = 开发者模式已关闭
updates-dev-off-restart = 开发者模式已关闭。重启 { $device } 后即可恢复正常休眠。
updates-install-search = 安装更新
updates-version = 版本
updates-check = 检查更新
updates-whats-new = 更新日志
updates-auto-off = 已关闭，仅在手动检查时检查更新。
updates-auto-dev = 开发版默认关闭。
updates-auto-every = 每 { $hours } 小时，在开启 Wi-Fi 启动或唤醒时检查。
updates-auto-check = 自动检查
updates-auto-check-search = 自动检查更新
updates-go-back = 回退至 { $version }
updates-downloads = 下载项
updates-installed-version = 已安装：Verso { $version }
updates-kw-version = 关于, 构建, 版本
updates-kw-check = 升级, 新版本, 检查更新
updates-kw-whats-new = 发布说明, 更新日志, 变更
updates-kw-go-back = 降级, 回退, 旧版本
wifi-summary-on = 已开启
wifi-summary-off = 已关闭
wifi-summary-auto = 自动
wifi-note-turning-on = 正在开启…
wifi-note-turning-off = 正在关闭…
wifi-note-checking = 正在检查 Wi-Fi…
wifi-note-manual-until-sleep = 保持开启直至 { $device } 休眠，之后恢复自动。
wifi-note-auto-on = 自动模式。当前有需求，已开启。
wifi-note-auto-off = 自动模式。有需求前保持关闭。
wifi-note-on-ssh = 已开启。关闭 Wi-Fi 也会同时停止 SSH。
wifi-note-on-saved = 已开启，使用在 { $device } 设置中保存的网络。
wifi-note-off = 已关闭，开启后可连接已保存的 Wi-Fi 网络。
wifi-note-unknown = 无法读取 Wi-Fi 状态，请重新打开“设置”重试。
wifi-auto-note-90s = 有需要时自动开启 Wi-Fi，闲置 90 秒后自动关闭。
wifi-auto-note-later = 将于下次打开 Verso 时生效。
wifi-auto-label = 自动 Wi-Fi
wifi-transfer = Wi-Fi 传书
wifi-transfer-code-label = 需要验证码
wifi-transfer-code-note = 关闭后，同一 Wi-Fi 下的任何人均可打开 Wi-Fi 传书。请仅在受信任的网络中关闭。
wifi-section-developers = 开发者
wifi-ssh-label = SSH 服务
wifi-kw-wifi = 无线, 网络, 联网, wifi
wifi-kw-auto = 无线, 网络, 自动
wifi-kw-transfer = 上传, 传书, 发送, 电脑, 浏览器
wifi-kw-code = 验证码, 配对码, 密码, pin, 登录
wifi-kw-ssh = 终端, 远程, 开发者, ssh
ssh-note-starting = 正在启动…
ssh-note-stopping = 正在停止…
ssh-note-port-keys = 端口 { $port }，仅限密钥登录
ssh-note-host-ip =
    ssh -p { $port } root@{ $host }.local
    或 root@{ $ip }。关闭 Verso 后仍会保持运行，不用时请关闭以省电。
ssh-note-ip =
    ssh -p { $port } root@{ $ip }
    关闭 Verso 后仍会保持运行，不用时请关闭以省电。
ssh-note-waiting-wifi = 已开启，正在等待 Wi-Fi 连接…
ssh-note-no-wifi-connection = 已开启，但 Wi-Fi 尚未连接。请在 { $device } 设置中检查网络。
ssh-note-no-network = 已开启，但当前无网络。请先开启 Wi-Fi 连接网络。
sync-dir-auto = 自动
sync-dir-manual = 手动
sync-preset-other = 其他
sync-summary-check-only = { $server } · 仅检查
sync-summary-send-only = { $server } · 仅发送
sync-summary-manual = { $server } · 手动
sync-ago-just-now = 刚刚
sync-ago-minutes =
    { $count ->
       *[other] { $count } 分钟前
    }
sync-ago-hours =
    { $count ->
       *[other] { $count } 小时前
    }
sync-ago-earlier = 更早之前
sync-note-wrong-login = 用户名或密码错误。修改登录信息前，自动同步将暂停。
sync-note-synced = { $when }已同步。
sync-note-unreachable = 无法连接服务器（上次尝试：{ $when }）。
sync-note-error = { $error }（上次尝试：{ $when }）。
sync-note-idle = 发送尚未上传的进度，并检查当前打开书籍的进度。
sync-now = 立即同步
sync-label = 同步
sync-search = 进度同步
sync-off-note = 通过 BookOrbit 或 KOReader 同步服务器，在手机、网页阅读器或其他电纸书上无缝续读。
sync-check-server = 检查服务器
sync-send-position = 发送阅读进度
# The row on Progress sync that opens Sync options; a short form of its title.
sync-options-row = 同步选项
sync-kw-sync = 同步, 进度, 位置, bookorbit, koreader, crosspoint, readest, 服务器
sync-kw-check = 同步, 自动, 手动, 拉取, 检查
sync-kw-send = 同步, 自动, 手动, 推送, 发送
sync-kw-actions = 检查, 发送, 同步
sync-http-warning = 此服务器未加密：你的登录信息与阅读进度可能在网络中被读取。
sync-http-warning-highlights = 此服务器未加密：你的登录信息、阅读进度与高亮可能在网络中被读取。
sync-koreader-note = KOReader 公共服务器。请先在 KOReader 中创建账号。
sync-crosspoint-library-note = 请先在 CrossPoint Sync 应用或其网站创建账号。该应用默认会隐藏缺少书名或文件名的书籍。
sync-server-login-missing = { $server } · 未设置登录
sync-username = 用户名
sync-password = 密码
sync-test-connection = 测试连接
sync-server-address-heading = 服务器地址
sync-enter-password = 输入密码
sync-server-search = 同步服务器
sync-not-set = 未设置
sync-address = 地址
sync-address-search = 同步服务器地址
sync-login = 用户名与密码
sync-testing = 正在测试连接…
sync-test-ok = 连接成功：地址与登录信息有效。
sync-test-unreachable = 无法连接服务器。
sync-test-error = { $error }。
sync-test-bookorbit-login = 用户名或密码错误。请使用 BookOrbit 中“设置 → KOReader”里的凭据，而非 BookOrbit 账号密码。
sync-test-idle = 仅检查地址与登录信息，不会同步进度。
sync-connected-toast = 已连接
sync-server-kw-preset = bookorbit, koreader, crosspoint, readest, kosync
sync-server-kw-address = 服务器, url, 地址
sync-server-kw-login = 登录, 账号, 用户名, 登入, 退出
sync-server-kw-test = 检查, 测试, 登录
sync-readest-note = 仅支持同步 EPUB 阅读进度，Readest 将在下次打开书籍时应用。
sync-readest-sign-in = 使用 Readest 登录
sync-readest-sign-in-again = 重新登录
sync-readest-account = 已登录：{ $username }
sync-readest-test-idle = 仅检查登录状态，不会同步进度。
sync-readest-getting-code = 正在获取验证码…
# { $link } is a short web address, such as web.readest.com/link. The code is shown below in large letters.
sync-readest-open = 扫描二维码，或访问 { $link } 并输入以下代码：
sync-readest-waiting = 正在等待授权…
sync-readest-sign-out = 退出登录
sync-readest-signing-out = 正在退出登录…
sync-readest-sign-out-anyway = 强制退出
sync-readest-signed-out = Readest 已将此 { $device } 退出登录
sync-readest-note-signed-out = Readest 已将此 { $device } 退出登录。重新登录前，自动同步将暂停。
sync-readest-err-expired = 登录码已过期
sync-readest-err-refused = Readest 拒绝了此登录请求
sync-readest-err-network = 无法连接 Readest：{ $error }
sync-readest-err-status = Readest 返回 { $code }
sync-readest-err-unreadable = 无法读取 Readest 的响应
sync-readest-err-storage = 无法保存 Readest 登录信息
sync-readest-err-key-id = 已保存的 Readest 密钥 ID 无效
sync-send-details = 发送书籍信息
sync-send-details-note = 同步进度时附带书名、作者、语言和文件名，便于服务器识别书目。
sync-server-kw-details = 同步, 元数据, 书名, 作者, 文件名
sync-send-highlights = 发送高亮
sync-send-highlights-note = 将你的高亮与笔记单向发送至服务器，不会从服务器拉回；服务器可能会将其转发给已关联的其他服务。
sync-send-highlights-readest-note = 笔记、颜色与编辑内容不会同步过去。
sync-send-highlights-unsupported = 此服务器不支持接收高亮。
sync-server-kw-highlights = 同步, 高亮, 笔记, 摘录
sync-opt-minutes =
    { $count ->
       *[other] { $count } 分钟
    }
sync-opt-never = 从不
sync-opt-always = 始终
sync-opt-open-only = 仅开书时
sync-opt-wake-only = 仅唤醒时
sync-opt-checks-off = 已关闭检查
sync-opt-no-reading-send = 阅读时不发送
sync-opt-every-min =
    { $count ->
       *[other] 每 { $count } 分钟
    }
sync-opt-wifi-never = 不开 Wi-Fi
sync-opt-wifi-always = 始终开 Wi-Fi
sync-opt-default = 默认
sync-opt-check-open = 打开书籍时检查
sync-opt-check-wake = { $device } 唤醒时检查
sync-opt-check-manual-note = 仅在“检查服务器”设为“自动”时生效。
sync-opt-both-checks-off-note = 两项均关闭时等同于“手动”（仅点击“立即同步”时检查）。
sync-opt-send-reading = 阅读时发送
sync-opt-send-every-note = 超过此间隔后在翻页时发送；关闭书籍与休眠时始终发送。
sync-opt-send-manual-note = 仅在“发送阅读进度”设为“自动”时生效。
sync-opt-turn-wifi = 同步时开启 Wi-Fi
sync-opt-wifi-auto-note = 在打开、唤醒或关闭书籍时，电量高于此值或充电时开启。“立即同步”始终会开启 Wi-Fi。
sync-opt-wifi-manual-note = 仅在启用“自动 Wi-Fi”（设置 → Wi-Fi 与传书）时生效。
sync-opt-kw-check-open = 同步, 检查, 打开, 书籍
sync-opt-kw-check-wake = 同步, 检查, 唤醒, 休眠
sync-opt-kw-send-every = 同步, 发送, 间隔, 阅读, 分钟
sync-opt-kw-wifi = 同步, 无线, 电量, wifi
sync-opt-match = 书籍匹配方式
sync-opt-match-contents = 文件内容
sync-opt-match-filename = 文件名
sync-opt-match-note = 请与其他设备保持一致。
sync-opt-by-filename = 按文件名
sync-opt-kw-match = 同步, 匹配, 文档, 二进制, 文件名, calibre

## 词典与查词 (#19)

# $error is a technical reason; $folder a path.
dicts-warn-folder-settings = 无法读取词典文件夹设置，仅搜索 Verso 文件夹。{ $error }
dicts-warn-folder-absent = { $folder } 不可用。
dicts-warn-folder-limit = { $folder } 内文件过多，部分词典可能未显示。
dicts-warn-sets-not-added = 无法将新词典添加到分组。{ $error }
dicts-warn-prefs-unreadable = 无法读取词典偏好设置，已按扫描顺序启用全部词典。修改任意词典将覆盖已保存的偏好。{ $error }
dicts-err-forget-present = 仅可移除缺失的词典记录，请先重新扫描。
dicts-err-delete-failed = 无法删除词典。{ $error }
dicts-err-delete-missing = 该词典已卸载。
dicts-err-delete-not-native = 此处仅可删除 Verso 文件夹内的词典。
dicts-err-delete-read-detail = 无法读取已安装的词典。
dicts-err-delete-stopped = 词典服务已停止，请重试。
dicts-err-prefs-reread = 词典偏好设置已恢复可读，为避免覆盖未作更改，请重新操作。
dicts-err-prefs-too-big = 词典偏好设置超出 1 MiB 上限，请先删除无用分组或移除缺失词典记录。
dicts-assigned-to = 已分配给 { $name }
dicts-built-in = 内置
dicts-card-always-bottom = 始终位于底部
dicts-card-away-from-word = 避开所选词弹出
dicts-card-away-sub = 关闭时：小卡片将避开所选词弹出
dicts-card-text-size = 字号
dicts-card-text-size-hint = 自动模式会跟随正文大小（9 至 14 pt），也可在卡片上点击 Aa 调整。
dicts-delete = 删除
dicts-delete-dictionary = 删除…
dicts-delete-dictionary-message = 要删除“{ $name }”吗？其文件将从 Verso 词典文件夹中移除，并从所有分组中清除。此操作无法撤销。
dicts-delete-dictionary-title = 删除词典
dicts-delete-set-message = 要删除“{ $name }”吗？其词典顺序、开关状态和语言分配都将被移除。使用该分组的书籍将改用对应语言的分组或默认分组。
dicts-delete-set-title = 删除分组
dicts-deleting = 正在删除…
dicts-detail-from-pack = 来自「获取词典」：{ $name }。
dicts-detail-read-error = 读取错误：
dicts-detail-source = 来源：
dicts-detail-source-path = 来源路径：
dicts-details = 详情
dicts-details-title = 词典详情
dicts-disable = 禁用
dicts-edit-language-codes = 编辑语言代码
dicts-editor-languages-placeholder = 语言代码
dicts-editor-set-placeholder = 分组名称
dicts-enable = 启用
dicts-enter-set-name = 请输入分组名称
dicts-folders = 文件夹
dicts-forget = 移除词典记录
dicts-forget-sub = 从所有分组中清除其偏好设置
dicts-get-dictionaries = 获取词典
dicts-hint-languages = 语言代码以英文逗号分隔，如 en, ru, fr；留空则清除。指定语言后会将其从原分组移出。
dicts-hint-new = 新建分组默认关闭全部词典，请按查询优先级依次开启。
dicts-hint-rename = 为此词典分组命名。
dicts-invalid-language-tag = 无效的语言标签
dicts-languages = 语言
dicts-loc-needs-preparation = 需预处理 · { $location }
dicts-loc-read-error = 读取出错 · { $location }
dicts-lookup-card = 查词卡片
dicts-missing = 已缺失
dicts-missing-details = 磁盘上已找不到此词典。在移除记录前，其在各分组中的顺序与开关状态仍会保留。
dicts-missing-title = 缺失的词典
dicts-move-error = 无法移动此词典，请点击「重新扫描」后重试。
dicts-new-set = 新建分组
dicts-no-read-error = 无读取错误。
dicts-not-installed = 未安装
dicts-note-card = 卡片将按上次关闭时的尺寸打开，可点击 × 旁的展开按钮切换。横屏时，底部即右侧。
dicts-note-checking = 正在检查词典…
dicts-note-dictionary-other = 此词典位于其他文件夹中，此处仅可关闭。
dicts-note-dictionary-pack = 此词典来自「获取词典」，请在那里移除。
dicts-remove-in-get-dictionaries = 前往「获取词典」移除
dicts-note-empty-set = 未找到词典。请添加文件夹，或将 StarDict 文件复制到 Verso 的词典文件夹。
dicts-note-set = 查词时按编号顺序依次检索词典。点击圆圈可开启或关闭。
dicts-note-sets = 更改会自动保存。点击条目进行管理。
dicts-note-warnings = 部分文件夹或偏好设置存在问题，点击查看详情。
dicts-note-wordforms = 当词典未收录某个词形时，用于查找其词元。点击条目查看详情。
dicts-problems-title = 词典问题
dicts-rename = 重命名
dicts-rescan = 重新扫描
dicts-retry-reading = 重试读取
dicts-save-prefs-error = 无法保存词典偏好设置：{ $error }
dicts-save-setting-error = 无法保存设置
dicts-section-options = 选项
dicts-set-default = 默认
dicts-set-fallback-sub = 未指定分组时的默认回退
dicts-set-languages-sub = 语言：{ $languages }
dicts-set-no-languages = 未指定语言
dicts-title = 词典
dicts-title-dictionary = 词典
dicts-title-new-set = 新建分组
dicts-title-rename-set = 重命名分组
dicts-title-set = 词典分组
dicts-title-set-languages = 分组语言
dicts-unassigned = 未分配
dicts-unavailable = 该词典已不可用
dicts-unreadable-tap = 无法读取 · 点击查看详情
dicts-wordforms = 词形还原
dicts-wordforms-builtin-detail = Verso 内置。
dicts-wordforms-details-title = { $language }词形还原
dicts-wordforms-error-detail = 无法读取，因此{ $language }词汇无法查找词元。点击「重新扫描」可重试。
dicts-wordforms-files = hunspell 文件夹中的文件：{ $files }
dicts-wordforms-footer = 当词典中未收录所选{ $language }词时，Verso 会自动改查其词元。
dicts-wordforms-hunspell-detail = 来源：Hunspell 词典 { $dictionary }（{ $encoding }）。
dicts-wordforms-need-attention =
    { $count ->
       *[other] { $count } 项需注意
    }
dicts-wordforms-none = 尚未安装
dicts-wordforms-not-installed-detail = 尚未安装。当新版本提供时，可在「设置 → 更新与下载 → 下载」中获取{ $language }词形还原。
dicts-wordforms-not-used = 未使用（{ $why }）：{ $files }
dicts-wordforms-offer-sub = 未安装 · 需下载 { $size }
dicts-wordforms-pack-detail = 来源：{ $source }
dicts-wordforms-row-title = { $language }词形还原
dicts-wordforms-russian-available = 可下载俄语
dicts-wordforms-unsupported-detail = Hunspell 词典 { $dictionary } 使用 { $encoding } 编码，Verso 无法读取，因此{ $language }词汇无法查找词元。请安装 UTF-8 版本后点击「重新扫描」。
dicts-wordforms-unsupported-sub = 不支持 { $encoding } 编码 · 请使用 UTF-8 版本
dicts-wordforms-unused-first = 仅使用按名称排序的首个文件
dicts-wordforms-unused-own = { $language }已使用自带词形还原
lookup-action-extend = 扩展
lookup-action-highlight = 高亮
lookup-action-note = 笔记
lookup-action-search = 搜索
lookup-bar-dict = 词典
lookup-bar-extend = 扩展
lookup-bar-highlight = 高亮
lookup-bar-note = 笔记
lookup-bar-search = 搜索
lookup-bar-translate = 翻译
lookup-bar-wiki = 维基
lookup-base-forms-of =
    { $count ->
       *[other] “{ $query }”的词元
    }
lookup-char-count =
    { $count ->
       *[other] { $count } 个字符
    }
lookup-choice-chosen = 已选
lookup-choice-this-book = 当前书籍
lookup-choose-language = 选择语言
lookup-connecting-wifi = 正在连接 Wi-Fi…
lookup-dict-current = 当前
lookup-download = 下载
lookup-download-size = 下载（{ $size }）
lookup-empty-query = 输入要查询的词
lookup-entry-count =
    { $count ->
       *[other] { $count } 条释义
    }
lookup-forms-hint = 俄语词形还原可将变位词还原为词元，例如从 читала 查到 читать。
lookup-found-count = 找到 { $count } 条
lookup-layout-error = 无法排版此文本：{ $error }
lookup-looking-up = 正在查词…
lookup-entry-no-text = 该词条没有可显示的文本释义。
lookup-entries-omitted = [其余词条已省略]
lookup-manage = 管理词典
lookup-match-base-form = { $headwords }（词元）
lookup-match-current = 当前
lookup-match-parts = { $headwords }（拆分词）
lookup-msg-disabled = 所有词典均已禁用，请打开「词典」开启。
lookup-msg-incomplete = 搜索未完成：部分词典无法读取。请打开「管理词典」查看详情。
lookup-msg-missing = 未找到词典。请将 StarDict 词典添加到 Verso 的 dictionaries/ 文件夹，然后打开「词典」点击「重新扫描」。
lookup-msg-no-result = 未找到释义。请编辑上方词汇，或切换词典分组。
lookup-msg-no-result-long = 未找到释义，请尝试切换其他词典分组。
lookup-msg-read-error = 无法读取该词条。请打开「管理词典」查看详情，或选择其他结果。
lookup-parts-of = “{ $query }”的拆分词
lookup-picker-back = 返回
lookup-picker-choose-set = 为本书选择词典分组
lookup-picker-no-languages = 未指定语言
lookup-picker-set-change = 分组：{ $set } · 切换
lookup-preparing = 正在准备…
lookup-provider-deepl-api-key = 使用你的 API 密钥
lookup-provider-deepl-no-from = 不支持从{ $language }翻译，将改用 Google
lookup-provider-deepl-no-into = 不支持翻译为{ $language }，将改用 Google
lookup-provider-google = Google 翻译
lookup-provider-google-sub = 无需配置
lookup-retry = 重试
lookup-save-prefs-error = 无法保存词典偏好设置
lookup-searching = 正在搜索…
lookup-size-automatic = 自动
lookup-submit = 查词
lookup-tab-dictionary = 词典
lookup-tab-translate = 翻译
lookup-tab-wikipedia = 维基百科
lookup-title-dictionary = 查词
lookup-title-translate = 翻译文本
lookup-title-wikipedia = 搜索维基百科
lookup-translate-already-in = 原文已是{ $language }
lookup-translate-already-in-body = 原文与目标语言相同，请改选其他语言。
lookup-translate-auto = 自动
lookup-translate-auto-detected = 自动（{ $language }）
lookup-translate-detect-auto = 自动检测
lookup-translate-fallback-from = { $service } · DeepL 不支持从{ $language }翻译
lookup-translate-fallback-into = { $service } · DeepL 不支持翻译为{ $language }
lookup-translate-fallback-no-key = { $service } · 未保存 DeepL 密钥
lookup-translate-into-which = 翻译为哪种语言？
lookup-translate-unasked = 编辑上方文本以进行翻译。
lookup-translate-waiting = 正在翻译…
lookup-wiki-empty-article = 该条目暂无可显示的文本。
lookup-wiki-no-article-edit = 请编辑上方关键词，或切换其他语言。
lookup-wiki-no-exact = 无精确匹配 · { $count }
lookup-wiki-opening = 正在打开“{ $title }”…
lookup-wiki-other-matches = 其他匹配
lookup-wiki-redirected = 重定向自“{ $from }”
lookup-wiki-result-count =
    { $count ->
       *[other] { $count } 条结果
    }
lookup-wiki-searching = 正在搜索{ $language }维基百科…
lookup-wiki-unasked = 编辑上方关键词以进行搜索。
lookup-word-placeholder = 词汇
online-err-busy = 当前网络请求过于频繁，请稍等一分钟后重试。
online-err-choose-another-language = 请选择其他语言。
online-err-connecting = 请稍后重试。
online-err-no-article = 条目可能已被移动或删除。
online-err-no-connection = 请确认附近有已保存的网络，然后重试。
online-err-query-too-long = 每次请仅查询少数几个词。
online-err-quota = 已达本月字符额度上限。请在设置中切换为 Google，或稍后再试。
online-err-refused = 服务返回了“{ $code }”，请稍后再试。
online-err-status = 服务返回错误 { $code }，请稍后再试。
online-err-text-too-long = 单次最多可选 4,000 个字符。
online-err-timeout = 网络连接可能较慢。
online-err-title-busy = { $service } 繁忙
online-err-title-connecting = Wi-Fi 正在连接中
online-err-title-language = { $service } 不支持该语言
online-err-title-no-article = 未找到条目
online-err-title-no-connection = 无法连接 Wi-Fi
online-err-title-problem = { $service } 出现问题
online-err-title-query-too-long = 查询内容过长
online-err-title-quota = { $service } 额度已用尽
online-err-title-same-language = 源语言与目标语言相同
online-err-title-text-too-long = 待翻译文本过长
online-err-title-timeout = { $service } 响应超时
online-err-title-tls = 无法建立安全连接
online-err-title-unauthorized = { $service } 拒绝了此 API 密钥
online-err-title-unreachable = 无法连接至 { $service }
online-err-title-wifi-off = Wi-Fi 已关闭
online-err-tls = 请检查 { $device } 的日期和时间是否正确，然后重试。
online-err-too-large = 返回内容过大，无法显示。
online-err-unauthorized = 请在「设置 → 词典与翻译 → 翻译」中检查 DeepL API 密钥，或在 Wi-Fi 传输中粘贴。
online-err-unreachable = 当前网络可能无法访问互联网。
online-err-unreadable = 无法解析返回内容。
online-err-wifi-off = 请在顶部面板或 { $device } 设置中开启 Wi-Fi 后重试。

## 初始设置、Wi-Fi 传输、下载与获取词典 (#20)

setup-page-welcome = 欢迎
setup-page-library = 书库
setup-page-turning = 翻页
setup-page-layout = 页面排版
setup-page-koreader = 从 KOReader 导入
setup-page-ready = 准备就绪
setup-skip = 跳过
setup-back = 上一步
setup-next = 下一步
setup-finish = 开始阅读
setup-skip-setup = 跳过向导
setup-start = 开始
setup-add-folder = 添加其他文件夹…
setup-welcome-subtitle = 开始前请完成几项基本选择，之后随时可在「设置」中修改。
setup-library-intro = Verso 会显示下方已开启文件夹及其子文件夹中的 EPUB、PDF、FB2、漫画、Markdown 与纯文本书籍。
setup-turning-hint-portrait = 点击上方页面即可试用，左右滑动同样可以翻页。
setup-turning-hint-landscape = 点击左侧页面即可试用，左右滑动同样可以翻页。
setup-zone-back = 上一页：向前翻页。
setup-zone-next = 下一页：向后翻页。
setup-zone-menu = 菜单：目录、笔记、字号等。
setup-zone-bookmark = 书签：添加或取消书签。
setup-corner-note = 再次点击即可取消书签。
setup-gesture-menu = 点击页面中央打开菜单。
setup-gesture-drawer = 从顶部下滑可调节亮度、Wi-Fi 与设置。
setup-gesture-lookup = 长按词语即可查词典。
setup-gesture-bookmark = 点击右上角添加书签。
setup-updates-every = 每 { $hours } 小时检查一次，仅在 Wi-Fi 已开启时进行。
setup-ready-rerun = 重新运行向导：设置 → 帮助。
setup-koreader-intro = 将书库中所有书籍的阅读进度、高亮、笔记和书签从 KOReader 导入。
setup-waiting-library = 正在等待书库扫描…
setup-page-count = { $current } / { $total }
transfer-stop-title = 停止 Wi-Fi 传输？
transfer-stop-message = 仍有文件正在接收，立即停止将取消传输。
transfer-keep-waiting = 继续等待
transfer-stop-button = 停止
transfer-restart-title = 重启 Verso 以应用更改
transfer-restart-button = 重启
transfer-exit-button = 退出
transfer-restart-message = 你通过 Wi-Fi 修改了 Verso 数据。Verso 仅在启动时读取这些数据，在此之前可能会覆盖你的更改。请立即重启以使其生效。
transfer-exit-message = 你通过 Wi-Fi 修改了 Verso 数据。请退出并重新打开 Verso 以应用更改；在此之前可能会被覆盖。直接退出不会保存。
transfer-later-toast = 重新启动前，Verso 可能会覆盖你的更改。
transfer-restarting = 正在重启…
transfer-stopping = 正在停止…
transfer-start-again = 重新开启
transfer-saved-networks = Verso 使用 { $device } 设置中已保存的网络。
transfer-starting-title = 正在开启 Wi-Fi…
transfer-waiting-title = 正在等待 Wi-Fi 连接…
transfer-no-network-title = Wi-Fi 尚未连接
transfer-no-network-note = 请在 { $device } 设置中检查网络，然后重试。
transfer-stopped-title = Wi-Fi 传输已停止
transfer-stopped-idle-note = 为节省电量，无活动 10 分钟后会自动停止。
transfer-stopped-slept-note = { $device } 休眠时会自动停止。
transfer-failed-wifi-title = 无法开启 Wi-Fi
transfer-failed-wifi-note = 请重试，或在 { $device } 设置中开启 Wi-Fi。
transfer-failed-port-title = 端口 80 已被占用
transfer-failed-port-note = { $device } 上有其他程序正在使用该端口。
transfer-failed-server-title = 无法启动 Wi-Fi 传输
transfer-failed-server-note = 请重试，详情请查看 verso.log。
transfer-open-prompt = 在手机或电脑浏览器中打开
transfer-or-ip = 或 { $ip }
transfer-code-label = 访问码
transfer-code-note = 仅限同一 Wi-Fi 网络。二维码已包含访问码。
transfer-locked-label = 登录已锁定
transfer-locked-note = 访问码错误次数过多。请点击「完成」后重新打开 Wi-Fi 传输以获取新访问码。
transfer-no-code-label = 无需访问码
transfer-no-code-note = 同一 Wi-Fi 下的任何人都可访问。可在「设置 → Wi-Fi 与传输」中重新开启访问码。
transfer-received-label = 已接收
transfer-received-empty = 发送过来的书籍和词典将显示在这里。
transfer-activity-receiving = 接收中…
transfer-activity-deleted = 已删除：{ $name }
transfer-activity-dictionary = 词典：{ $name }
transfer-setting-catalogs-saved = 已保存网页端配置的书目
transfer-setting-sync-saved = 已保存同步登录信息
transfer-setting-translate = 翻译：{ $provider }
calibre-title = Calibre
calibre-disconnect = 断开连接
calibre-slept-title = 已断开连接
calibre-slept-note = { $device } 休眠时会自动断开连接。
calibre-searching-title = 正在查找 Calibre…
calibre-start-note = 在 Calibre 中点击「连接/共享」，然后点击「启动无线设备连接」。
calibre-connecting-title = 正在连接 { $host }…
calibre-connected-title = 已连接到“{ $library }”
calibre-connected-note = 位于 { $host }。从 Calibre 发送的书籍会出现在你的书库中。
calibre-not-found-title = 未找到 Calibre
calibre-not-found-note = 在 Calibre 中点击「连接/共享」，再点击「启动无线设备连接」，并确保电脑在同一 Wi-Fi 下。如仍未找到，请在「设置 → 书库 → Calibre」中输入地址。
calibre-failed-address-title = Calibre 地址无效
calibre-failed-address-note = 请在「设置 → 书库 → Calibre」中检查，格式如 192.168.1.20:9090。
calibre-failed-connect-title = 无法连接 { $host }
calibre-failed-connect-note = 请确认 Calibre 的无线设备连接仍处于开启状态，然后重试。
calibre-failed-connect-typed-note = 请在「设置 → 书库 → Calibre」中检查地址，并确认无线设备连接已开启。
calibre-failed-library-title = 无法接收书籍
calibre-failed-lost-title = 连接已中断
calibre-failed-lost-note = Calibre 或 Wi-Fi 网络已停止响应。
calibre-ended-title = Calibre 已断开连接
calibre-ended-note = Calibre 主动结束了连接。
calibre-wrong-password-title = 密码错误
calibre-wrong-password-note = Calibre 需要密码，请在「设置 → 书库 → Calibre」中检查。
calibre-busy-title = Calibre 正忙
calibre-busy-note = Calibre 已连接到 { $device }，请先在那边断开后再试。
calibre-busy-another = 另一台设备
calibre-received-label = 已接收
calibre-received-empty = 从 Calibre 发送的书籍将显示在这里。
calibre-receiving = 正在接收“{ $title }”
calibre-receiving-count = { $this } / { $total }
calibre-received =
    { $count ->
       *[other] 已接收 { $count } 本书
    }
calibre-deleted =
    { $count ->
       *[other] 已删除 { $count } 本书
    }
calibre-not-received = 未接收
calibre-connect = 连接 Calibre
calibre-connect-note = 请先在 Calibre 中点击「连接/共享」，再点击「启动无线设备连接」。
calibre-kw-connect = calibre, 无线, 发送到设备, 传书, wireless
calibre-address = Calibre 地址
calibre-address-automatic = 自动
calibre-address-note = 自动模式会在当前 Wi-Fi 中查找 Calibre；若无法发现，请输入 Calibre 显示的地址，如 192.168.1.20:9090。
calibre-kw-address = ip, 主机, 端口, 服务器, 地址, host, port
calibre-address-invalid = 请输入类似 192.168.1.20:9090 的地址。
calibre-address-is-catalog = 书目地址请填写在「书库 → 书目」中。
calibre-password = 密码
calibre-password-none = 无
calibre-kw-password = 密码, password
calibre-folder-default = 首个书库文件夹
calibre-folder-default-sub = 位于 { $folder }
calibre-err-no-library-folder = 请先添加一个书库文件夹。
calibre-err-records-read = 无法读取 Calibre 已发送的书籍列表。
calibre-err-records-save = 无法保存 Calibre 已发送的书籍列表：{ $error }
calibre-err-file-name = 无法生成文件名：{ $error }
calibre-err-make-folder = 无法创建文件夹 { $folder }。
calibre-err-folder = 无法将书籍发送到 { $folder }：{ $error }。
calibre-err-restart-first = 请先在 { $device } 上重启 Verso。
calibre-err-name-taken = { $device } 上已存在来自 Calibre 的同名书籍。
calibre-err-format = Verso 无法读取此类书籍格式。
calibre-err-write = 无法写入书籍：{ $error }
calibre-err-save-book = 无法保存书籍：{ $error }
calibre-err-delete = 无法删除 { $name }：{ $error }
downloads-install = 安装
downloads-remove = 移除
downloads-row-installed = 已安装 · { $size }
downloads-row-available = 需下载 { $size }
downloads-row-from-file = 来自 { $device } 本地文件 · { $size }
downloads-row-update-first = 需下载 { $size } · 请先更新 Verso
downloads-checking = 正在检查可用下载…
downloads-note = 安装或移除字体与词形还原需要重启 Verso。你的书籍、设置和阅读进度均会保留。
downloads-empty-title = 暂无可用下载
downloads-empty-note = 当新版本提供可选字体和词形还原时，将显示在这里。
downloads-update-first = 请先更新 Verso
downloads-update-first-note = 下载项来自最新版本 Verso { $version }，请前往「设置 → 更新与下载」升级。
module-remove-title = 移除 { $name }？
module-remove-message = Verso 将重启回到首页以移除该项。其占用的 { $size } 文件会在下次更新或下载时清理。
module-install-message = { $about }需下载 { $download }，安装后占用 { $unpacked }。Verso 将重启回到首页以完成安装。
module-install-from-file-message = { $about }直接从 { $device } 上的 { $size } 文件安装，无需下载。安装后占用 { $unpacked }。Verso 将重启回到首页以完成安装。
module-fonts-reopen-note = Verso 需要重新排版书籍，首次打开可能会稍慢。
module-blocked-remove = 请正常启动 Verso 后再移除下载项。
module-blocked-install = 请正常启动 Verso 后再安装下载项。
get-dicts-heading-books = 书库书籍对应语言
get-dicts-heading-others = 其他语言
get-dicts-state-installed = 已安装
get-dicts-state-update = 更新
get-dicts-state-waiting = 等待中
get-dicts-state-preparing = 准备中…
get-dicts-state-downloading = 下载中 { $percent }%
get-dicts-state-unpacking = 解压中…
get-dicts-state-installing = 安装中…
get-dicts-state-removing = 移除中…
get-dicts-thesaurus = { $language }同义词典
get-dicts-licence = 许可协议：{ $licence }。
get-dicts-source = 来源：{ $url }
get-dicts-search-placeholder = 语言或词典
get-dicts-needs-newer = 更新 Verso
get-dicts-failed = 失败
get-dicts-note-fetching = 正在获取词典列表…
get-dicts-note-stale = 当前显示 { $date } 的列表。{ $error }
get-dicts-note-checking = 正在检查新词典…
get-dicts-note-ready = 词典会在后台安装，完成后即可使用。点击条目查看详情。
get-dicts-toast-removed = 已移除 { $name }
get-dicts-toast-ready = { $name } 已就绪
get-dicts-empty-search = 无匹配词典
get-dicts-empty = 暂无可显示的词典
pack-sheet-installed = 已安装：{ $unpacked }。
pack-sheet-removing = 正在移除，将释放 { $unpacked }。
pack-sheet-large = 文件较大：需下载 { $download }，安装后占用 { $unpacked }。建议先接通电源。
pack-sheet-update = 更新：需下载 { $download }，安装后占用 { $unpacked }。
pack-sheet-available = 需下载 { $download }，安装后占用 { $unpacked }。
pack-sheet-needs-newer = 需要 Verso { $version } 或更高版本，请在「设置 → 更新与下载」中更新。
get-dicts-action-update = 更新
get-dicts-action-stop = 停止

## 星期与阅读统计 (#25)

weekday-short-1 = 周一
weekday-short-2 = 周二
weekday-short-3 = 周三
weekday-short-4 = 周四
weekday-short-5 = 周五
weekday-short-6 = 周六
weekday-short-7 = 周日
weekday-initial-1 = 一
weekday-initial-2 = 二
weekday-initial-3 = 三
weekday-initial-4 = 四
weekday-initial-5 = 五
weekday-initial-6 = 六
weekday-initial-7 = 日
stats-books-count =
    { $count ->
       *[other] { $count } 本书
    }
stats-books-empty-all = 尚未阅读任何书籍。
stats-books-empty-finished = 尚未读完任何书籍。
stats-books-finished-count =
    { $count ->
       *[other] 已读完 { $count } 本
    }
stats-calendar-landscape-note = { $duration } · { $days }天
stats-calendar-tap-hint = 点击日期查看阅读记录
stats-cell-hours-min = { $hours }h{ $minutes }
stats-chart-daily = 每日阅读
stats-chart-days-read = 已读 { $days }
stats-chart-days-read-goal = 已读 { $days } · 目标 { $goal }
stats-chart-monthly = 每月阅读
stats-chart-weekly = 每周阅读
stats-chart-yearly = 每年阅读
stats-chart-pages-goal = 已读 { $days } · 目标 { $goal } 页
stats-compact-min = { $minutes }分
stats-compact-pages = { $pages }页
stats-daily-goal-heading = 每日阅读目标
stats-daily-goal-label = 每日目标
stats-day-empty = 当天暂无阅读记录。
stats-day-summary = { $duration } · { $pages } · { $sessions }
stats-day-title = { $date } { $weekday }
stats-days =
    { $count ->
       *[other] { $count } 天
    }
stats-days-compact = { $days }天
stats-empty-note = 打开一本书读上几页，你的阅读时长、连续阅读与历史记录就会显示在这里。
stats-empty-title = 暂无阅读统计
stats-filter-all = 全部
stats-filter-finished = 已读完
stats-finished-date = 读完日期：{ $date }
stats-finished-on = { $date } 读完
stats-first-read = 首次阅读：{ $date }
stats-goal-kind-pages = 页数
stats-goal-kind-time = 时长
stats-goal-left = 还差 { $duration }
stats-goal-met = 已达标
stats-goal-pages-label =
    { $count ->
       *[other] { $formatted } 页
    }
stats-goal-pages-left =
    { $count ->
       *[other] 还差 { $formatted } 页
    }
stats-goal-pages-pill =
    { $count ->
       *[other] 目标：{ $goal } 页
    }
stats-goal-pages-today-progress =
    { $count ->
       *[other] 今日 { $done }/{ $goal } 页
    }
stats-goal-pill = 目标：{ $goal }
stats-goal-today-progress = 今日 { $done }/{ $goal }
stats-group-by-book = 按书籍分组
stats-kpi-avg-day = 日均阅读
stats-kpi-books-finished = 读完书籍
stats-kpi-days-read = 阅读天数
stats-kpi-pages-read = 阅读页数
stats-kpi-reading-pace = 阅读速度
stats-kpi-time-read = 阅读时长
stats-legend-less = 少
stats-legend-more = 多
stats-longest-label = 最长
stats-month-finished =
    { $count ->
       *[other] 读完 { $count } 本
    }
stats-no-sessions = 暂无阅读记录
stats-no-time-logged = 未记录时长
stats-pace-wpm = { $wpm } 词/分
stats-pages =
    { $count ->
       *[other] { $formatted } 页
    }
stats-period-month = { $year }年{ $month }
stats-period-range = { $y1 } – { $y2 }
stats-period-week = { $year }年{ $m1 }{ $d1 }日 – { $m2 }{ $d2 }日
stats-reading-sessions = 阅读记录（{ $count }）
stats-removed-from-library = 已从书库移除
stats-removed-tag = 已移除
stats-reset = 重置
stats-reset-book = 重置
stats-reset-book-title = 重置阅读统计？
stats-reset-book-message = 将删除《{ $title }》的阅读时长、页数和阅读记录，但保留读完日期。此操作无法撤销。
stats-reset-done = 阅读统计已重置
stats-reset-error = 无法重置阅读统计
stats-save-goal-error = 无法保存目标
stats-save-setting-error = 无法保存设置
stats-sessions-count =
    { $count ->
       *[other] { $count } 次阅读
    }
stats-set-goal = 设置目标
stats-short-hours = { $hours }时
stats-short-hours-min = { $hours }时{ $minutes }分
stats-short-kpages = { $thousands }k
stats-span-all-time = 全部
stats-span-month = 月
stats-span-week = 周
stats-span-year = 年
stats-status-finished = 已读完
stats-status-rereading = 重读中
stats-streak-label = 连续阅读
stats-tab-books = 书籍
stats-tab-calendar = 日历
stats-tab-overview = 概览
stats-thousands-sep = ,
stats-title = 阅读统计
stats-under-min-short = <1分
stats-untimed-finished = 已标记为读完。Verso 中未记录阅读时长（来自导入或此前已读完）。
stats-untimed-finished-on = 于 { $date } 标记为读完。Verso 中未记录阅读时长（来自导入或此前已读完）。
stats-untitled = 无标题
stats-zero-mins = 0 分钟

## Wi-Fi Transfer Web App (#27)

web-book-added = 已添加《{ $title }》。
web-book-added-as = 已添加《{ $title }》（保存为 { $filename }）。
web-book-dnf = 已弃读
web-book-dnf-progress = 已弃读 · { $percent }%
web-book-done = 已读完
web-book-done-rereading = 已读完 · 重读 { $percent }%
web-book-download-title = 下载 { $name }
web-book-finished-title = 读完于 { $date }
web-book-invalid-header = { $name }：此文件不是有效的 { $format } 文件。其他文件请使用“文件”标签页。
web-book-new = 未读
web-book-unsupported = { $name }：此处仅支持添加 EPUB、PDF、FB2、漫画（CBZ、CBT）、Markdown 和纯文本（TXT）书籍。其他文件请使用“文件”标签页。
web-book-word = 书籍
web-books-drop = 将书籍拖放到此处，或
web-books-empty = 书库中还没有书籍。
web-books-formats = 支持 .epub、.pdf、.fb2、.fbz、.fb2.zip、.cbz、.cbt、.md、.markdown 和 .txt 文件。
web-books-group-loose = 根目录书籍
web-books-group-root-loose = { $root }（根目录）
web-books-group-store-books = 商店书籍
web-books-readonly = 由于你在“文件”中修改了 Verso 的数据，书籍列表在 Verso 重启前为只读。请在 { $device } 上点按“完成”，再点按“重启”。
web-books-search-empty = 没有与“{ $query }”匹配的书籍。
web-cancel = 取消
web-catalog-add = 添加书目
web-catalog-address = 地址
web-catalog-confirm-delete = 这将从 Verso 中移除该书目。已下载的书籍仍会保留在书库中。
web-catalog-delete-failed = 无法移除该书目。
web-catalog-edit = 编辑 { $name }
web-catalog-empty = 暂无书目。添加一个即可在这台 { $device } 上通过 Wi-Fi 下载书籍。
web-catalog-http-hint = 此书目未加密：你的登录信息可能会在网络上被读取。
web-catalog-name = 名称
web-catalog-password = 密码
web-catalog-password-hint = 密码不会再次显示：留空即可保留已保存的密码。此页面未加密，同一网络中的其他人可能读取登录信息，请仅在可信网络中输入。
web-catalog-password-placeholder = 已保存（留空保留原密码）
web-catalog-preset = 预设
web-catalog-readonly = 由于你在“文件”中修改了 Verso 的数据，书目在 Verso 重启前为只读。请在 { $device } 上点按“完成”，再点按“重启”。
web-catalog-remove = 移除
web-catalog-save = 添加书目
web-catalog-save-edited = 已保存书目。
web-catalog-save-failed = 无法保存书目。
web-catalog-saved = 已添加“{ $name }”。
web-catalog-username = 用户名
web-choose-dest-first = 请先选择目标文件夹。
web-choose-files = 选择文件
web-close = 关闭
web-confirm-delete-all-title = 删除“{ $name }”中的全部内容？
web-confirm-delete-book = 这将从 { $device } 中删除此书籍文件及你的阅读进度。
web-confirm-delete-dict = 这将从 Verso 文件夹中删除此词典及其索引缓存。
web-confirm-delete-file = 这将从 { $device } 中删除此文件。
web-confirm-delete-folder-fallback = 这将删除此文件夹及其中的所有内容。
web-confirm-delete-koreader = KOReader 及其所有设置、阅读进度和高亮都将被永久删除。此操作无法撤销。
web-confirm-delete-library = 这是（或包含）书库文件夹：其中的所有书籍及其阅读进度都将被删除。此操作无法撤销。
web-confirm-delete-link = 这将从 { $device } 中移除此链接（不会删除目标文件）。
web-confirm-delete-shot = 这将从 { $device } 中删除此截图。
web-confirm-delete-title = 删除“{ $name }”？
web-create = 创建
web-deepl-key-hint = 免费版密钥（在 deepl.com 每月可用最多 500,000 字符）以 :fx 结尾；Pro 密钥会自动识别。DeepL 不支持的语言将回退到 Google 翻译。密钥仅保存在此 { $device } 上，且不会包含在问题报告中。此页面未加密，同一网络中的其他人可能读取密钥，请仅在可信网络中粘贴。
web-deepl-key-label = DeepL API 密钥
web-deepl-key-placeholder = 粘贴 DeepL API 密钥（免费版以 :fx 结尾）
web-deepl-key-removed = 已移除 DeepL API 密钥。
web-deepl-key-saved = 已保存 DeepL API 密钥并切换到 DeepL。
web-deepl-paste-first = 请先粘贴 DeepL API 密钥。
web-deepl-remove = 移除密钥
web-deepl-save = 保存密钥
web-deepl-saved-badge = ✓ 已保存
web-delete = 删除
web-delete-book-failed = 无法删除该书籍。
web-delete-dict-failed = 无法删除该词典。
web-delete-everything = 全部删除
web-delete-failed = 无法删除。
web-delete-label = 删除 { $name }
web-delete-shot-failed = 无法删除该截图。
web-deleted-item = 已删除“{ $name }”。
web-dict-fallback-name = 词典
web-dict-incomplete = 词典文件不完整。
web-dict-installed = 已安装 { $name }。
web-dict-start-failed = 无法开始上传词典。
web-dict-unpacking = 正在解压…
web-dict-unsupported-archive = { $name }：不支持的压缩包格式。请先解压，或重新打包为 .zip、.tar.gz 或 .tar.bz2。
web-dict-unsupported-file = { $name }：请发送 .zip、.tar.gz、.tar.bz2 压缩包或散装 StarDict 文件。其他文件请使用“文件”标签页。
web-dict-upload-cancelled = 已取消上传词典。
web-dict-upload-incomplete = 词典上传未完成，请重试。
web-dict-words =
    { $count ->
       *[other] { $formatted } 个词条
    }
web-dicts-drop = 将 StarDict 压缩包或散装文件拖放到此处，或
web-dicts-empty = 尚未安装词典。
web-dicts-formats = 支持 .zip、.tar.gz、.tar.bz2 或散装 .ifo/.idx/.dict/.syn 文件。
web-dicts-installed =
    { $count ->
       *[other] 已安装 { $count } 本词典
    }
web-dismiss = 关闭
web-download = 下载
web-download-all-zip = 全部下载（.zip）
web-download-label = 下载 { $name }
web-enter-name = 请输入名称。
web-files-drop = 将文件拖放到此处，或
web-files-files-count =
    { $count ->
       *[other] { $count } 个文件
    }
web-files-folders-count =
    { $count ->
       *[other] { $count } 个文件夹
    }
web-files-locked = 只读：Verso 或越狱环境需要保持此项原样。如需修改，请开启开发者模式：在 { $device } 上进入“设置 → 更新与下载”，连续点按版本号 5 次。
web-files-locked-system = 只读（即使在开发者模式下也不可修改）：{ $device } 系统需要保持此项原样。
web-files-live-note = 此处的更改将在 Verso 重启后生效：请在 { $device } 上点按“完成”，再点按“重启”。重启前“书籍”标签页为只读。
web-restart-first = 请先重启 Verso 以应用更改：在 { $device } 上点按“完成”。
web-files-protected = 你可以打开此文件夹并向其中添加文件，但不能重命名、移动或删除它：Verso 或 { $device } 需要它保留在原位。
web-files-show-hidden = 显示隐藏文件
web-files-shortcut-books = 书籍
web-files-shortcut-fonts = 字体
web-files-shortcut-dictionaries = 词典
web-files-shortcut-exports = 导出
web-files-shortcut-screenshots = 截图
web-files-shortcut-sleep = 休眠壁纸
web-files-shortcut-reports = 报告
web-files-shortcut-everything = 全部文件
web-folder-create-failed = 无法创建文件夹。
web-folder-created = 已创建文件夹“{ $name }”。
web-folder-empty = 此文件夹为空。
web-folder-holds = 此文件夹包含 { $files } 和 { $folders }（{ $size }）。其中的所有内容都将被删除。
web-folder-holds-more = 此文件夹包含超过 { $files } 和 { $folders }（{ $size }）。其中的所有内容都将被删除。
web-folder-name-placeholder = 文件夹名称
web-folder-open-failed = 无法打开该文件夹。
web-folder-readonly = 此文件夹为只读。
web-footer-source = 源代码（AGPLv3）
web-gone-body = 请在 { $device } 上重新打开 Wi-Fi 传书，然后刷新此页面。
web-gone-title = Wi-Fi 传书已停止
web-hl-all = 全部高亮
web-hl-all-error = 无法加载高亮。
web-hl-all-filter-empty = 没有符合筛选条件的高亮。
web-hl-all-results =
    { $count ->
       *[other] { $count } 条结果
    }
web-hl-all-search-label = 搜索全部高亮
web-hl-all-search-placeholder = 搜索全部高亮…
web-hl-books-count =
    { $count ->
       *[other] { $count } 本含高亮的书籍
    }
web-hl-bookmarks-count =
    { $count ->
       *[other] { $count } 个书签
    }
web-hl-by-book = 按书籍
web-hl-chip-bookmarks = 书签
web-hl-chip-notes = 笔记
web-hl-color-blue = 蓝色
web-hl-color-green = 绿色
web-hl-color-orange = 橙色
web-hl-color-pink = 粉色
web-hl-color-yellow = 黄色
web-hl-count =
    { $count ->
       *[other] { $count } 条高亮
    }
web-hl-copy = 复制
web-hl-copied = 已复制
web-hl-download-label = 下载 { $name } 的高亮
web-hl-download-title = 下载 Markdown 高亮
web-hl-empty = 暂无高亮。
web-hl-filter-label = 筛选高亮
web-hl-notes-count =
    { $count ->
       *[other] { $count } 条笔记
    }
web-hl-preview-bookmark = 书签
web-hl-preview-error = 无法加载此书的高亮。
web-hl-preview-label = 预览 { $name } 的高亮
web-hl-preview-loading = 正在加载高亮…
web-hl-preview-note = 笔记
web-hl-preview-search-empty = 没有与“{ $query }”匹配的高亮。
web-hl-preview-search-label = 搜索此书的高亮
web-hl-preview-search-placeholder = 搜索高亮…
web-hl-preview-title = 预览高亮
web-hl-preview-untitled = 无标题
web-hl-preview-untitled-chapter = 无标题章节
web-hl-search-empty = 没有与“{ $query }”匹配的含高亮书籍。
web-hl-show-more = 显示更多（剩余 { $count } 条）
web-hl-style-highlight = 高亮
web-hl-style-strikethrough = 删除线
web-hl-style-underline = 下划线
web-hl-view-label = 高亮视图
web-kept-existing = 已保留原有文件：{ $name }。
web-loading = 正在加载…
web-login-busy = 请稍等片刻再试。
web-login-locked = 验证码错误次数过多，登录已锁定：请在 { $device } 上点按“完成”，然后重新打开 Wi-Fi 传书以获取新验证码。
web-login-new-code = 尝试次数过多。{ $device } 上现已显示新验证码。
web-login-wrong = 验证码无效，请核对 { $device } 上显示的验证码。
web-more-queued =
    { $count ->
       *[other] 还有 { $count } 项排队中
    }
web-move = 移动
web-move-confirm-title = 移动“{ $name }”？
web-move-dialog-title = 移动“{ $name }”
web-move-failed = 无法移动。
web-move-here = 移至此处
web-move-label = 移动 { $name }
web-needs-documents-move = { $device } 将书籍保存在“documents”文件夹中：移动后，{ $device } 的原版首页将找不到这些书籍。
web-needs-documents-rename = { $device } 将书籍保存在“documents”文件夹中：重命名后，{ $device } 的原版首页将找不到这些书籍。
web-needs-koreader-move = KOReader 需要此文件夹：移动后，KOReader 将无法启动。
web-needs-koreader-rename = KOReader 需要此文件夹：重命名后，KOReader 将无法启动。
web-needs-library-move = 这是（或包含）Verso 的书库文件夹：移动后，Verso 将不再显示其中的书籍，直到你在“设置 → 书库”中添加新位置。
web-needs-library-rename = 这是（或包含）Verso 的书库文件夹：重命名后，Verso 将不再显示其中的书籍，直到你在“设置 → 书库”中添加新位置。
web-new-folder-btn = + 新建文件夹
web-new-folder-label = 新文件夹名称
web-new-name-label = 新名称
web-no-folders-here = 此处没有文件夹。
web-ok = 确定
web-provider-google = Google 翻译
web-rename = 重命名
web-rename-confirm-title = 重命名“{ $name }”？
web-rename-dialog-title = 重命名“{ $name }”
web-rename-failed = 无法重命名。
web-rename-label = 重命名 { $name }
web-replace = 替换
web-replace-body = 此文件夹中已存在同名文件。
web-replace-title = 替换“{ $name }”？
web-save = 保存
web-save-to = 保存到：
web-search-books-label = 搜索书籍
web-search-books-placeholder = 搜索书籍…
web-search-highlighted-label = 搜索含高亮书籍
web-settings-catalogs = 书目
web-settings-sync = 同步
web-settings-translation = 翻译
web-shot-close = 关闭预览
web-shot-next = 下一张截图
web-shot-prev = 上一张截图
web-shot-view = 查看 { $name }
web-shot-viewer-label = 截图预览 — 使用左右方向键浏览，按 Esc 关闭
web-shots-count =
    { $count ->
       *[other] { $count } 张截图
    }
web-shots-empty = 暂无截图。在 { $device } 上，下拉顶部抽屉点按“截图”磁贴，3 秒后即可截屏。
web-shots-newest = 最新优先
web-shots-oldest = 最早优先
web-shots-sort-label = 排序截图
web-signin-code-label = 验证码
web-signin-connect = 连接
web-signin-prompt = 请输入 { $device } 上显示的验证码。
web-signin-warning = 此页面未加密：请仅在可信网络中使用 Wi-Fi 传书。
web-size-b = { $value } B
web-size-gb = { $value } GB
web-size-kb = { $value } KB
web-size-mb = { $value } MB
web-status-battery = 电量 { $percent }%
web-status-battery-charging = 电量 { $percent }%，充电中
web-status-free = 可用 { $size }
web-sync-address = 服务器地址
web-sync-address-needs-password = 请为新服务器重新输入密码。
web-sync-enter-password = 请先输入密码。
web-sync-http-hint = 此服务器未加密：你的登录信息和阅读位置可能会在网络上被读取。
web-sync-koreader-hint = 已在 { $device } 上选择 KOReader 公共服务器，因此无需填写服务器地址。
web-sync-crosspoint-hint = 已在 { $device } 上选择 CrossPoint Sync 托管服务器，因此无需填写服务器地址。
web-sync-readest-hint = Readest 需在 { $device } 上登录：设置 → 阅读 → 进度同步。
web-sync-readest-signed-in-hint = 已登录 Readest。Readest 需在 { $device } 上登录或退出：设置 → 阅读 → 进度同步。
web-sync-login = 进度同步登录
web-sync-mode-off = 进度同步已关闭。请在 { $device } 上开启并选择服务器：设置 → 阅读 → 进度同步。
web-sync-mode-on = 请在 { $device } 上开关同步或选择服务器：设置 → 阅读 → 进度同步。
web-sync-password = 密码
web-sync-password-hint = 此 { $device } 上仅保存密码的哈希值，且不会再次显示：留空即可保留已保存的密码。此页面未加密，同一网络中的其他人可能读取登录信息，请仅在可信网络中输入。
web-sync-password-placeholder = 已保存（留空保留原密码）
web-sync-readonly = 由于你在“文件”中修改了 Verso 的数据，同步设置在 Verso 重启前为只读。请在 { $device } 上点按“完成”，再点按“重启”。
web-sync-save-failed = 无法保存同步设置。
sync-web-address-too-long = 地址过长。
sync-web-address-spaces = 地址不能包含空格。
sync-web-address-scheme = 地址须以 https:// 或 http:// 开头。
sync-web-address-needs-password = 请为新服务器重新输入密码。
sync-web-invalid-username = 用户名无效。
sync-web-password-empty = 请输入密码。
sync-web-password-too-long = 密码过长。
web-sync-saved = 已保存同步登录信息。请在 { $device } 上点按“测试连接”进行验证。
web-sync-username = 用户名
web-tab-books = 书籍
web-tab-dictionaries = 词典
web-tab-files = 文件
web-tab-highlights = 高亮
web-tab-screenshots = 截图
web-tab-settings = 设置
web-translate-hint-deepl = DeepL（{ $tier }）已用于其支持的语言；其他语言将回退到 Google 翻译。
web-translate-hint-deepl-no-key = 已选择 DeepL，但尚未保存 API 密钥 — 在下方粘贴密钥前将使用 Google 翻译。
web-translate-hint-google = 正在使用 Google 翻译，无需 API 密钥即可开箱即用。
web-translate-readonly = 由于你在“文件”中修改了 Verso 的数据，翻译设置在 Verso 重启前为只读。请在 { $device } 上点按“完成”，再点按“重启”。
web-ai-readonly = 由于你在“文件”中修改了 Verso 的数据，AI 设置在 Verso 重启前为只读。请在 { $device } 上点按“完成”，再点按“重启”。
web-translate-save-failed = 无法保存翻译设置。
web-translate-switched-deepl = 已切换到 DeepL。
web-translate-switched-google = 已切换到 Google 翻译。
web-translation-provider = 翻译服务
web-upload-cancelled = 已取消上传 { $name }。
web-upload-failed-status = 上传失败（{ $status }）。
web-upload-incomplete = { $name }：上传未完成，请重试。
web-uploaded-file = 已上传 { $name }。
web-uploading = 正在上传

## Text Sheet, Reader Menu, Layout, Reader, Search & Notes (#29)

text-sheet-tab-text = 文字
text-sheet-tab-format = 排版
text-sheet-font = 字体
text-sheet-font-cap = 字体
text-sheet-size-cap = 字号
text-sheet-weight-cap = 字重
text-sheet-line-spacing-cap = 行距
text-sheet-contrast-cap = 字深
text-sheet-word-spacing-cap = 词距
text-sheet-word-spacing = 词距
text-sheet-alignment-cap = 对齐
text-sheet-paragraphs-cap = 段落
# Under Paragraphs: the gap between paragraphs with Spaced or Both.
text-sheet-paragraph-spacing = 段距
text-sheet-paragraph-spacing-cap = 段距
text-sheet-hyphenation = 断字
text-sheet-book-styles = 原书样式
text-sheet-book-margins = 原书边距
# A switch: whether the book's own line heights count.
text-sheet-book-line-spacing = 原书行距
text-sheet-align-book = 原书
text-sheet-align-left = 左对齐
text-sheet-align-justify = 两端对齐
text-sheet-para-book = 原书
text-sheet-para-indent = 缩进
text-sheet-para-spaced = 间距
text-sheet-para-both = 两者
text-sheet-pt = { $value } pt
font-publisher = 原书字体
font-inter-default = Inter（默认）
font-loading = 正在加载字体…
font-more = 更多字体…
font-more-faces = { $faces } · { $size } 下载
font-more-size = { $size } 下载
reader-menu-contents = 目录
reader-menu-notes = 笔记
reader-menu-view = 视图
reader-menu-layout = 版式
layout-title = 页面版式
layout-bar-top = 顶栏
layout-bar-bottom = 底栏
layout-margin-side = 左右
layout-margin-top = 顶部
layout-margin-bottom = 底部
layout-progress-off = 关闭
layout-progress-top = 顶部
layout-progress-bottom = 底部
layout-margin-mm = { $value } mm
layout-picker-nothing = 无
layout-bars-cap = 状态栏
layout-progress-line-cap = 进度条
layout-chapter-marks = 章节刻度
layout-margins-cap = 边距
layout-margins-mm-cap = 边距（mm）
layout-reset = 重置
layout-two-pages = 横屏双页显示
layout-text-to-footer = 正文延伸至底栏
layout-tap-slot-hint = 点按槽位可更改显示内容
reader-opening-book = 正在打开书籍
reader-err-corrupt-epub = 此 EPUB 文件已损坏（压缩包异常或缺少目录），无法打开。
reader-err-corrupt-fb2 = 此 FB2 压缩文件已损坏，无法打开。
reader-laying-out = 正在排版…
reader-book-fallback = 书籍
reader-save-place-error = 无法保存阅读位置
reader-save-text-error = 无法保存文字设置
reader-open-picture-error = 无法打开此图片
reader-no-panels-found = 本页未检测到分格
reader-select-text-error = 无法选中文字
reader-highlight-style-error = 无法记住高亮样式
reader-save-dict-set-error = 无法保存此书的词典组
reader-save-wiki-lang-error = 无法保存此书的维基百科语言
reader-save-translate-lang-error = 无法保存翻译语言
reader-save-translate-service-error = 无法保存翻译服务
reader-save-card-size-error = 无法保存卡片大小
reader-save-lookup-text-size-error = 无法保存查词字号
reader-back-previous = 返回原位置
reader-back-page = 返回第 { $page } 页
end-read-in = 耗时 { $time } 读完
end-read-in-days =
    { $days ->
       *[other] 耗时 { $time }，跨越 { $days } 天
    }
end-undo = 撤销
end-home = 首页
end-next-book = 下一本：{ $title }
end-finished = 已读完
offer-lost = 找不到你的 KOReader 阅读位置，已从开头打开。
offer-another-device = 另一台设备
offer-card-title = { $device }：第 { $page } 页 · { $percent }%
offer-ahead = 领先于当前页
offer-behind = 落后于当前页
offer-ahead-at = { $age } · 领先于当前页
offer-behind-at = { $age } · 落后于当前页
offer-go-there = 前往该页
offer-stay-here = 留在此页
sync-pill-go-there = { $device }：第 { $page } 页 · 前往
image-fit = 适应
bookmark-remove-title = 移除书签及其笔记？
bookmark-remove-several-message = 本页有多个书签，其中包含笔记。移除书签也会同时删除笔记。
bookmark-remove-one-message = 此书签附带笔记。移除书签也会同时删除笔记。
bookmark-remove-action = 移除
search-title = 书内搜索
search-placeholder = 字词或短语
search-submit = 搜索
search-return = 返回
search-return-page = 返回第 { $page } 页
search-result-page = { $chapter } · 第 { $page } 页
search-results = 结果
search-show-bar = 展开栏
search-counter = { $current } / { $total }
search-prompt = 输入字词或短语
search-error = 无法搜索此书：{ $error }
search-searching = 正在搜索… { $percent }%
search-searching-matches =
    已找到 { $count ->
       *[other] { $count } 处匹配
    } · { $percent }%
search-no-matches = 未找到“{ $query }”
search-matches =
    { $count ->
       *[other] { $count } 处匹配
    }
search-first-matches =
    { $count ->
       *[other] 前 { $count } 处匹配
    }
notes-title = 笔记
notes-note-title = 笔记
notes-bookmark-label = 书签
notes-not-ready = 高亮尚未准备好保存，请稍后再试。
notes-highlight-missing = 此高亮已不存在。
notes-filter-all = 全部
notes-filter-highlights = 高亮
notes-filter-bookmarks = 书签
notes-import-button = 从 KOReader 导入
notes-export = 导出
notes-exporting = 正在导出…
notes-exported-to = 已导出至 { $path }
notes-export-error = 导出失败：{ $error }
notes-jump-passage = 跳转至段落
notes-jump-page = 跳转至页面
notes-remove = 移除
notes-add-note = 添加笔记
notes-edit-note = 编辑笔记
notes-delete-note = 删除笔记
notes-adjust = 调整
notes-retry-saving = 重试保存
notes-koreader-path-placeholder = KOReader 元数据路径
notes-write-placeholder = 写一条笔记
notes-locating = 正在定位…
notes-unresolved = 未定位
notes-row-note = 笔记：{ $note }
notes-blank-page = 无文字页面
notes-page-short = 第 { $page } 页
notes-page-with-book = 第 { $screen } 页（原书 { $book }）
notes-no-color-highlights = 暂无{ $color }高亮
notes-empty-highlights = 暂无高亮
notes-empty-bookmarks = 暂无书签
notes-empty-all = 暂无高亮或书签
notes-loading = 正在加载笔记…
notes-load-error = 无法加载高亮：{ $error }
notes-saved = 已保存
notes-saved-after-retry = 重试后已保存
notes-save-error = 无法保存高亮和笔记：{ $error }
notes-bookmark-error = 无法添加书签：{ $error }
notes-limit-note = 每条笔记最多可输入 { $limit } 个字符。
notes-import-validating = 正在读取并校验…
notes-import-error =
    无法预览此次导入：{ $error }

    请重新预览以继续。
notes-import-path-changed = 路径已更改，请预览新文件以查看其内容。
notes-import-choose-file = 请选择 metadata.epub.lua 文件并预览导入内容。
notes-import-confirm = 确认导入
notes-import-preview = 预览导入
notes-import-text-changed = 文字排版已变化，请重新预览导入。
notes-import-highlights-changed = 高亮已变化，请重新预览导入。
notes-import-summary =
    新增：{ $highlights ->
       *[other] { $highlights } 条高亮
    }、{ $bookmarks ->
       *[other] { $bookmarks } 个书签
    } · { $duplicates } 项已导入 · { $unresolved } 项未定位 · { $unsupported } 项不支持
notes-import-unresolved-highlights = 未定位的高亮将以无页码形式导入。
notes-import-unresolved-bookmarks = 未定位的书签将被跳过。
notes-import-one-way = 单向导入，不会修改 KOReader 原文件。
extend-previous = 上一页
extend-next = 下一页
extend-done = 完成
extend-save = 保存
extend-cancel = 取消

## Home, Books, Library & Book Details (#31)

common-delete = 删除
book-author-unknown = 未知作者
book-details-author = 作者：{ $author }
book-details-file = 文件：{ $path }
book-details-format = 格式：{ $format }
book-details-language = 语言：{ $language }
book-details-metadata-error = 元数据错误：{ $error }
book-details-series = 系列：{ $series }
book-details-status = 状态：{ $status }
book-details-status-pinned = 状态：{ $status }（已置顶到首页）
book-details-status-removed = 状态：{ $status }（已从首页移除）
book-details-title = 详情
book-stats-days-read = 阅读天数：{ $days }
book-stats-first-read = 首次阅读：{ $date }
book-stats-heading = 阅读统计
book-stats-pace = 阅读速度：{ $pace } 词/分钟
book-stats-pages-read = 已读页数：{ $pages }
book-stats-time-read = 阅读时长：{ $duration }
book-status-did-not-finish = 已弃读
book-status-finished = 已读完
book-status-new = 未读
book-status-rereading = 重读 { $percent }%
home-card-library = 书库
home-card-stats = 阅读统计
home-card-stats-short = 统计
home-choose-folders = 选择文件夹
home-continue-reading = 继续阅读
home-crash-details = 详情
home-crash-help = 可通过“Wi-Fi 传书 → 文件 → 报告”（或 USB）复制此报告，并附在问题反馈中。如需完整设备信息，请前往“设置 → 帮助 → 创建问题报告”。
home-crash-notice = Verso 意外退出，已保存崩溃报告。
home-crash-saved-to = 问题报告已保存至：
home-crash-title = Verso 意外退出
home-finding-books = 正在查找书籍
home-finding-books-ellipsis = 正在查找书籍…
home-folder-missing = Verso 找不到你的书库文件夹。它可能已被重命名、移动或删除。
home-no-books = 暂无书籍。Verso 支持阅读 EPUB、PDF、FB2、漫画、Markdown 和纯文本文件。
home-open-library-prompt = 从书库打开一本书即可开始阅读
home-recent-heading = 最近阅读
home-send-books = 通过 Wi-Fi 传书
home-start-reading = 开始阅读
home-stats-goal-met = 已达标 · 今日 { $amount }
home-stats-goal-met-short = 今日已达标
home-stats-goal-min = 今日 { $done }/{ $goal }
home-stats-goal-min-short = { $done }/{ $goal }
home-stats-goal-pages-short =
    { $count ->
       *[other] { $done }/{ $goal } 页
    }
home-stats-goal-pages-today =
    { $count ->
       *[other] 今日 { $done } / { $goal } 页
    }
home-stats-none-week = 本周尚未阅读
home-stats-none-yet = 暂无阅读记录
home-stats-pages-week = 本周 { $amount }
home-stats-today = 今日 { $duration }
home-stats-week = 本周 { $duration }
home-title = 首页
home-update-action = 更新
home-update-available = Verso { $version } 可用
home-update-from-file = 来自文件的 Verso { $version }
library-action-delete = 删除
library-action-delete-dots = 删除…
library-action-details = 详情
library-action-folder-details = 详情
library-action-mark-all-finished = 全部标为已读完
library-action-mark-all-unfinished = 全部标为未读完
library-action-mark-dnf = 标为已弃读
library-action-mark-finished = 标为已读完
library-action-mark-unfinished = 标为未读完
library-action-move = 移动
library-action-new-folder = 新建文件夹…
library-action-open = 打开
library-action-paste = 粘贴
library-action-pin = 置顶到首页
library-action-remove-home = 从首页移除
library-action-rename = 重命名…
library-action-search-folder = 在此文件夹中搜索
library-action-search-group = 在此分组中搜索
library-action-select = 选择
library-action-select-all = 全选
library-action-synopsis = 简介
library-action-unpin = 取消置顶
library-add-books-hint = 添加书籍后，点按“刷新”。
library-clash-apply-all = 应用到其余项目
library-clash-book = 此处已存在“{ $name }”或其 KOReader 数据。
library-clash-file = 此处已存在“{ $name }”。
library-clash-folder = 此处已存在名为“{ $name }”的文件夹。
library-clash-keep-both = 保留两者
library-clash-skip = 跳过
library-clash-title = 名称已存在
library-count-items =
    { $count ->
       *[other] { $count } 项
    }
library-count-other-files =
    { $count ->
       *[other] { $count } 个其他文件
    }
library-count-results =
    { $count ->
       *[other] { $count } 条结果
    }
library-counting-folder = 正在统计文件夹内容…
library-counting-selection = 正在统计已选项目…
library-create-button = 创建
library-delete-book-body = 《{ $title }》及其阅读进度将从此设备移除。
library-delete-book-error = 无法删除该书籍：{ $error }
library-delete-book-title = 删除书籍？
library-delete-books-with-progress =
    { $count ->
       *[other] { $count } 本书及其阅读进度
    }
library-delete-folder-body = “{ $name }”及其中的所有内容将从此设备移除：{ $items }。
library-delete-folder-empty =
    { $count ->
        [0] 空文件夹“{ $name }”将从此设备移除。
        [1] “{ $name }”及其中的空文件夹将从此设备移除。
       *[other] “{ $name }”及其中的 { $count } 个空文件夹将从此设备移除。
    }
library-delete-folder-partial = { $error }。中止前已移除 { $books }。
library-delete-folder-title = 删除文件夹？
library-delete-selection-body = { $items }将从此设备移除。
library-delete-selection-title = 删除所选项目？
library-delete-selection-with-folders = 所选项目及其文件夹中的所有内容将从此设备移除：{ $items }。
library-deleted-book-keep-sidecar = 已删除“{ $name }”，但无法移除其 KOReader 数据
library-deleted-items = 已删除 { $items }
library-deleted-items-sidecars = 已删除 { $items }（保留了 { $books } 的 KOReader 数据）
library-deleted-name = 已删除“{ $name }”
library-deleted-partial-header = 已删除 { $deleted } / { $total }：
library-deleted-sidecars-stayed = 已删除，但保留了它们的 KOReader 数据：
library-deleting = 正在删除…
library-deleting-items = 正在删除 { $items }…
library-deletion-incomplete-title = 删除未完成
library-empty = 空
library-empty-books = 暂无书籍
library-empty-folder = 此文件夹为空
library-empty-genres = 暂无分类。分类来自书籍自身标签：EPUB 主题、Calibre 标签、Markdown 标签。
library-empty-group = 此分组为空
library-empty-series = 暂无系列。系列来自 EPUB、FB2 和 Calibre 元数据。
library-finding-books = 正在查找书籍
library-finding-books-ellipsis = 正在查找书籍…
library-folder-books-including-subfolders = { $books }（含子文件夹）
library-folder-created = 已创建文件夹
library-folder-details-title = 文件夹详情
library-folder-name-placeholder = 文件夹名称
library-folder-path = 文件夹路径
library-folder-renamed = 已重命名文件夹
library-go-to-page = 跳转至页
library-loading-states = 正在加载阅读状态…
library-mark-confirm-finished = 标为已读完
library-mark-confirm-unfinished = 标为未读完
library-mark-folder-finished-body =
    { $count ->
       *[other] 将“{ $name }”及其子文件夹中的 { $count } 本书标为已读完？阅读位置将被保留。
    }
library-mark-folder-finished-title = 将文件夹标为已读完？
library-mark-folder-finished-unknown-body = 将“{ $name }”及其子文件夹中的书籍标为已读完？阅读位置将被保留。
library-mark-folder-unfinished-body =
    { $count ->
       *[other] 将“{ $name }”及其子文件夹中的 { $count } 本书标为未读完？它们将恢复到上次停读的位置。
    }
library-mark-folder-unfinished-title = 将文件夹标为未读完？
library-mark-folder-unfinished-unknown-body = 将“{ $name }”及其子文件夹中的书籍标为未读完？它们将恢复到上次停读的位置。
library-mark-group-finished-body =
    { $count ->
       *[other] 将“{ $name }”中的 { $count } 本书标为已读完？阅读位置将被保留。
    }
library-mark-group-finished-title = 全部标为已读完？
library-mark-group-finished-unknown-body = 将“{ $name }”中的书籍标为已读完？阅读位置将被保留。
library-mark-group-unfinished-body =
    { $count ->
       *[other] 将“{ $name }”中的 { $count } 本书标为未读完？它们将恢复到上次停读的位置。
    }
library-mark-group-unfinished-title = 全部标为未读完？
library-mark-group-unfinished-unknown-body = 将“{ $name }”中的书籍标为未读完？它们将恢复到上次停读的位置。
library-marked-dnf = 已标为弃读
library-marked-finished = 已标为已读完
library-marked-group-finished = 已将“{ $name }”中的 { $books } 标为已读完
library-marked-group-partial = 无法保存书籍状态：{ $error }。已标记 { $books }。
library-marked-group-unfinished = 已将“{ $name }”中的 { $books } 标为未读完
library-marked-unfinished = 已标为未读完
library-marking-progress = 正在标记“{ $name }”…
library-missing-folders-line1 =
    { $count ->
        [1] Verso 找不到书库文件夹 { $paths }。它可能已被重命名、移动或删除。
       *[other] Verso 找不到书库文件夹 { $paths }。它们可能已被重命名、移动或删除。
    }
library-missing-folders-line2 =
    { $count ->
        [1] 请重新选择文件夹；若它已恢复，请点按“刷新”。
       *[other] 请重新选择文件夹；若它们已恢复，请点按“刷新”。
    }
library-move-cancelled =
    { $skipped ->
        [0] 已移动 { $moved } / { $total } · 其余保留原位
       *[other] 已移动 { $moved } / { $total } · 跳过 { $skipped } 项 · 其余保留原位
    }
library-move-failed-header =
    { $skipped ->
        [0] 中止前已移动 { $moved } / { $total }。
       *[other] 中止前已移动 { $moved } / { $total }（跳过 { $skipped } 项）。
    }
library-move-incomplete-title = 移动未完成
library-move-partial-toast = 中止前已移动 { $moved } / { $total }
library-moved-items =
    { $skipped ->
        [0] 已移动 { $items }
       *[other] 已移动 { $items } · 跳过 { $skipped } 项
    }
library-new-folder-title = 新建文件夹
library-no-books-found-in = 在 { $paths } 中未找到书籍。
library-no-books-short = 暂无书籍
library-open-book-removed = 书籍已被移除
library-open-state-unreadable = 无法读取此书的保存位置，请稍后再试。
library-page-of = 第 { $page } / { $pages } 页
library-paste-choose-dest = 请选择目标文件夹
library-paste-choose-other = 请选择其他文件夹
library-paste-inside-moving = 无法粘贴到正在移动的文件夹内
library-paste-or-cancel-first = 请先粘贴或取消
library-pin-limit = 最多可置顶 { $max } 本书，请先取消置顶一本。
library-pinned = 已置顶到首页
library-removed-from-home = 已从首页移除
library-rename-button = 重命名
library-rename-folder-title = 重命名文件夹
library-row-dnf = 弃读
library-save-choices-error = 无法保存排序和视图：{ $error }
library-save-nav-error = 无法保存书库浏览位置：{ $error }
library-save-status-error = 无法保存书籍状态：{ $error }
library-scanning = 正在扫描…
library-scope-author = 当前作者
library-scope-folder = 当前文件夹
library-scope-genre = 当前分类
library-scope-group = 当前分组
library-scope-series = 当前系列
library-search-empty-scope = 此范围内没有书籍。
library-search-no-match = 没有匹配的书籍，请尝试其他书名、作者或文件名。
library-search-placeholder = 书名、作者、系列或分类
library-search-title = 搜索
library-selection-changed = 所选内容已变更，请重新选择
library-selection-count =
    { $count ->
       *[other] 已选 { $count } 项
    }
library-selection-moving = 正在移动 { $items }
library-selection-word = 已选
library-starts-with = 始于 { $start }
library-synopsis-empty = 此书暂无简介
library-synopsis-empty-sheet = 此书暂无简介。
library-synopsis-error = 无法读取简介：{ $error }
library-synopsis-title = 简介
library-title = 书库
library-unpinned = 已取消置顶
library-updated = 书库已更新
library-view-label = 视图
library-view-list = 列表
library-view-tiles = 网格

## AI 伴读

settings-page-ai = AI 伴读
settings-kw-ai = ai, openai, llm, gpt, gemini, claude, 大模型, 伴读, 前情回顾, 解释
settings-what-ai = AI 伴读设置
ai-summary-not-set = 未配置
ai-base-url = 接口地址
ai-model = 模型
ai-api-key = API 密钥
ai-api-key-placeholder = 输入 API 密钥
ai-settings-note = 兼容 OpenAI 接口。密钥仅保存在本机，并在问题报告中脱敏。
ai-clear-key = 移除 API 密钥
ai-wifi-transfer = 通过 Wi-Fi 传输粘贴
ai-key-saved = 已保存 AI API 密钥
ai-key-removed = 已移除 AI API 密钥
ai-kw-base-url = 地址, 接口, url, 服务器
ai-kw-model = 模型, gpt, gemini, claude, deepseek
ai-kw-api-key = 密钥, key, token
ai-kw-transfer = wifi, 传输, 粘贴, 浏览器
ai-config-err-too-long = 输入内容过长。
ai-config-err-invalid-url = 请输入有效的 http:// 或 https:// 接口地址。
ai-config-err-invalid-key = 这不是有效的 API 密钥。
ai-config-err-invalid-model = 请输入不含空格的有效模型名称。
lookup-tab-ai = AI
lookup-bar-ai = AI
lookup-title-ai = AI 解释
lookup-ai-unasked = 选中文本即可向 AI 提问。
lookup-ai-waiting = 正在思考…
lookup-ai-recap-title = AI 前情回顾
lookup-ai-recap-extracting = 正在提取前文…
lookup-ai-recap-waiting = 正在生成防剧透回顾…
lookup-ai-recap-empty-title = 暂无前文可回顾
lookup-ai-recap-empty-body = 请先多读几页后再使用前情回顾。
lookup-ai-recap-failed-title = 无法提取前文
lookup-ai-err-unauthorized = 请在「设置 → 词典与翻译 → AI 伴读」中检查 API 密钥，或在 Wi-Fi 传输中粘贴。
lookup-ai-err-quota = 请求受限或额度已用尽，请稍后再试或检查服务商配额。
lookup-ai-err-too-long-title = 所选内容过长
online-err-title-not-configured = 尚未配置 AI 伴读
online-err-not-configured = 请在「设置 → 词典与翻译 → AI 伴读」中填写接口地址、模型和 API 密钥，或通过 Wi-Fi 传输粘贴。
reader-ai-recap = AI 前情回顾
transfer-setting-ai-saved = 已保存 AI 伴读设置
web-settings-ai = AI 伴读
web-ai-base-url = 接口地址
web-ai-model = 模型
web-ai-api-key = API 密钥
web-ai-api-key-placeholder = 粘贴 API 密钥（留空则保留已保存的密钥）
web-ai-remove-key = 移除密钥
web-ai-hint = 兼容 OpenAI 对话补全接口。密钥仅保存在此 { $device } 上，并在问题报告中自动脱敏。留空则保留当前已保存的密钥。此页面未加密，请仅在可信网络下粘贴密钥。
web-ai-saved = 已保存 AI 伴读设置。
web-ai-key-removed = 已移除 AI API 密钥。
web-ai-save-failed = 无法保存 AI 伴读设置。
