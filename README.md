# Etherloom（灵织万象）— Minecraft 1.21.1 Fabric 模块化 Mod 框架

- **GitHub**: https://github.com/qimeng-yuan/etherloom
- **Mod ID**: `etherloom`

> 一个面向**多主题、多创造标签页**设计的 Fabric 1.21.1 模组框架，首个内置玩法模块为 **「提灯与光域（Lanterns & Light Domains）」**，并内置 **Curios API / Trinkets** 软联动饰品兼容层。

## 环境与版本配置

- **Minecraft**: `1.21.1`
- **Fabric Loader**: `0.20.1`
- **Fabric API**: `0.116.19+1.21.1`
- **Yarn Mappings**: `1.21.1+build.3`
- **Java**: `JDK 21`
- **可选联动**: Curios Fabric (`curios`) / Trinkets (`trinkets`) — 无硬性前置，未安装时自动回退至主/副手生效。

## 目录架构

```text
src/
├── main/
│   ├── java/com/Etherloom/
│   │   ├── EtherloomMod.java             # 模组主入口（在此注册新主题模块）
│   │   ├── core/                            # 跨模块共享基础设施
│   │   │   ├── ModConstants.java            # MOD_ID / Logger / Identifier 工具
│   │   │   ├── module/                      # ModModule 接口与 ModuleManager
│   │   │   ├── registry/CreativeTabManager.java  # 多创造标签页管理器
│   │   │   ├── compat/                      # Curios / Trinkets / 主副手统一查询桥接
│   │   │   └── event/PlayerTickBus.java     # 共享服务端玩家 Tick 分发器
│   │   └── modules/
│   │       ├── general/                     # 综合核心模块 -> 标签页「灵织万象 · 综合核心」
│   │       └── lantern/                     # 提灯与光域模块 -> 标签页「灵织万象 · 提灯与光域」
│   │           ├── component/               # 1.21.1 Data Component (LanternFuelComponent)
│   │           ├── fuel/                    # 可扩展燃料注册表 + 魂火/紫晶/炽焰实现
│   │           ├── item/                    # DomainLanternItem & LanternItems
│   │           └── domain/                  # LanternDomainTicker 光域执行器
│   └── resources/
│       ├── fabric.mod.json
│       ├── assets/etherloom/             # 语言文件、模型谓词覆盖、像素贴图
│       └── data/
│           ├── curios/tags/item/belt.json   # Curios 腰带槽位标签
│           ├── trinkets/tags/item/legs/belt.json # Trinkets 腰带槽位标签
│           └── Etherloom/                # 模组内部标签与 1.21.1 合成配方
└── client/
    └── java/com/Etherloom/
        ├── EtherloomClient.java          # 客户端主入口
        ├── core/                            # ClientModModule / ClientModuleManager
        └── modules/lantern/LanternClientModule.java # 提灯模型谓词 (fuel_type / lit)
```

## 如何在本工作区内构建（不污染其他盘）

已将 `gradle/wrapper/gradle-wrapper.properties` 的分发缓存指向项目目录（`distributionBase=PROJECT`）。
构建时建议同时将 `GRADLE_USER_HOME` 指向当前工作区内的 `.gradle-home`，可直接使用附带的 `build-local.bat`：

```bat
REM 1. 请先确保已准备好 JDK 21（若不想安装到 C 盘，可解压便携版 JDK 21 到工作区并设置 JAVA_HOME）
REM 2. 使用本地隔离缓存运行 Gradle（需本机或工作区有 gradle 或 gradle-wrapper.jar）
build-local.bat build
build-local.bat runClient
```

> 注：由于当前终端环境未预装 JDK / Gradle，本项目未联网下载 `gradle-wrapper.jar`；在 IDEA 中直接打开本目录（并在 Settings -> Build Tools -> Gradle 中将 Gradle user home 设为当前项目下的 `.gradle-home`）即可自动完成初始化与同步。

## 扩展指南

### 1. 新增一个全新主题模块 + 独立创造模式标签页
1. 新建包 `com.etherloom.modules.<你的模块名>` 并创建实现 `ModModule` 的类：
   ```java
   public final class AlchemyModule implements ModModule {
       public static final String TAB_ID = "alchemy";
       @Override public String id() { return "alchemy"; }
       @Override public void onInitialize() { /* 注册方块/物品/组件 */ }
       @Override public void registerCreativeTabs(CreativeTabManager tabManager) {
           tabManager.defineTab(TAB_ID, () -> new ItemStack(AlchemyItems.ICON));
           tabManager.addItems(TAB_ID, AlchemyItems.ITEM_A, AlchemyItems.ITEM_B);
       }
   }
   ```
2. 在 `EtherloomMod.java` 中追加 `ModuleManager.register(new AlchemyModule());`。
3. 在 `zh_cn.json` / `en_us.json` 中添加 `"itemGroup.etherloom.alchemy"`。

### 2. 新增一种提灯燃料光域
1. 实现 `LanternFuelType` 接口（定义原料、颜色、时长、半径与 `tickDomain(...)` 逻辑）。
2. 在 `LanternFuelRegistry.registerDefaults()` 中调用 `register(new YourFuel())`。
3. 创造模式「提灯与光域」标签页会自动生成该燃料的预装填提灯。

### 3. Curios API 联动说明
- **槽位声明**：`data/curios/tags/item/belt.json` 引用了 `#etherloom:lanterns`，任何加入该标签的提灯会自动支持佩戴到 Curios 腰带槽（同样已同步配置 `trinkets` 腰带槽）。
- **运行时检测**：`AccessoryCompat` 启动时自动检测 `curios` / `trinkets` 模组并绑定其 API，无需在编译期强依赖；未来如需接入 Curios 3D 腰间挂件渲染，可取消 `build.gradle` 中 `modCompileOnly` 的注释并扩展 `LanternClientModule`。
