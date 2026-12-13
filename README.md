# Blood PvP (bpvp)

轻量 PvP 状态插件：玩家双方发生 PvP 时给出提示并标记战斗状态，战斗中退出服务器会被处决，击杀判给对手。

## 功能

- 进入 PvP 时在屏幕下方短暂提示「你已进入pvp状态，请勿退出」
- 15 秒战斗标记，期间继续受击会刷新时间
- 状态结束时提示「你已脱离pvp状态，可安全退出」
- 战斗中退出服务器（含被踢出）自动处决，死亡消息判给对手
- 可复用 Combat 插件的 ActionBar 显示提示，未安装时退回原版 ActionBar

## 依赖

- Paper 1.20+
- Combat（可选，仅用于复用 ActionBar）

## 构建

环境要求：JDK 25。

```
./gradlew shadowJar
```

产物位于 `build/libs/`，已内置 Kotlin 标准库。

## 运行

将 jar 放入服务端 `plugins/`。本插件无指令、无数据文件，战斗状态仅在内存中维护。

## 许可证

本项目采用 [GNU Affero General Public License v3.0](./LICENSE)（AGPL-3.0）许可。

Copyright (C) 2026 ehun151
