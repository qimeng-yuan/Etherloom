# Etherloom（灵织万象）— Minecraft 1.21.1 NeoForge 模块化 Mod 框架

- **GitHub**: https://github.com/qimeng-yuan/etherloom
- **Mod ID**: `etherloom`
- **分支说明**：
  - `main`: **NeoForge 1.21.1 (`21.1.268`)**（当前主力开发分支）
  - `fabric`: Fabric 1.21.1 历史留档分支

> 一个面向**多主题、多创造标签页**设计的 NeoForge 1.21.1 模组框架，首个内置玩法模块为 **「提灯与光域（Lanterns & Light Domains）」**，并原生软联动官方 **Curios API / Accessories**。

## 环境与版本配置

- **Minecraft**: `1.21.1`
- **NeoForge**: `21.1.268`
- **ModDevGradle**: `2.0.149`
- **Java**: `JDK 21`
- **可选联动**: 官方 Curios API (`curios`) / Accessories (`accessories`) — 无硬性前置，未安装时自动回退至主/副手生效。

## 目录架构

```text
src/main/
├── java/com/etherloom/
│   ├── EtherloomMod.java                  # NeoForge 模组主入口（@Mod，在此注册新主题模块）
│   ├── core/                              # 跨模块共享基础设施
│   │   ├── ModConstants.java              # MOD_ID / Logger / ResourceLocation 工具
│   │   ├── module/                        # ModModule 接口与 ModuleManager
│   │   ├── registry/CreativeTabManager.java # 基于 DeferredRegister 的多创造标签页管理器
│   │   ├── compat/                        # 官方 Curios / Accessories / 主副手统一查询桥接
│   │   └── event/PlayerTickBus.java       # 基于 PlayerTickEvent.Post 的共享服务端 Tick 分发器
│   ├── mixin/
│   │   └── EntityVelocityMixin.java       # 灵魂沙/蜂蜜块双端防减速 Mixin
│   └── modules/
│       ├── general/                       # 综合核心模块 -> 标签页「灵织万象 · 综合核心」
│       └── lantern/                       # 提灯与光域模块 -> 标签页「灵织万象 · 提灯与光域」
│           ├── component/                 # 1.21.1 Data Component (LanternFuelComponent)
│           ├── fuel/                      # 魂火 / 紫晶 / 炽焰 / 万象 燃料实现
│           ├── item/                      # 空白提灯 / 4款已调谐提灯 / 自动续燃核心 / 万象灵烬
│           ├── recipe/                    # 合成台补料 & 自动续燃核心升级配方
│           └── domain/                    # LanternDomainTicker（含原生缓慢免疫事件）
├── templates/META-INF/neoforge.mods.toml  # NeoForge 元数据模板
└── resources/
    ├── etherloom.mixins.json
    ├── assets/etherloom/                  # 中英文本地化、模型、像素贴图
    └── data/
        ├── curios/tags/item/belt.json     # 官方 Curios 腰带槽标签
        ├── accessories/tags/item/belt.json# Accessories 腰带槽标签
        └── etherloom/                     # Curios 槽位绑定、物品标签、1.21.1 配方
```

## 工作区隔离构建（不污染其他盘）

使用附带的 `build-local.bat` 会自动将 `GRADLE_USER_HOME` 固定在当前工作区内的 `.gradle-home` 并调用 `D:\JAVA\JAVA 21` 与 `D:\gradle-8.14`：

```bat
build-local.bat clean build
build-local.bat runClient
```
