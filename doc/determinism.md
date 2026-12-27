# Minecraft 1.16.1 决定性导读

本模组默认开启决定性注入，无需 Fabric API。当前控制单位是 **一个随机实例的初始化种子**。调度部分继续配对单人内置服和客户端的逻辑刻，渲染帧率交给游戏。这里只提供 Java 控制接口，尚未实现脚本语法、操作录制或回放。

启动参数 `-Dtbc.deterministic=false` 可关闭整组注入，`-Dtbc.seed=123` 可改变默认根种子，缺省为 0。新版本改变了默认随机序列，旧的按端、调用者或声音名称写的规则需要重新定位实例。建议使用测试存档。

## 先预约一个实例

[RandomSite](../src/main/java/com/blom2333/determinism/RandomSite.java) 列出所有受控来源。用 **来源 + 从 0 开始的构造序号** 定位实例。下面的代码应在目标实例创建前执行。要覆盖标题界面、静态字段和启动期随机源，尽早在 Fabric 的 `preLaunch` 等入口执行，且先预约再引用可能触发初始化的游戏类。

```java
import com.blom2333.determinism.RandomSite;

// 在初始化方法中执行
RandomSite.TITLE_SCREEN.reserve(0, 5188L); // 首次标题拼写判定
RandomSite.ENTITY.reserve(7, 123L);        // 第 8 个 Entity 构造出的随机实例
RandomSite.SHUFFLE.reserve(0, 16L);       // 所有接管的单参数洗牌共用
RandomSite.WORLD.reserve(1, 42L);         // 首个 World 的 world.random
```

以 `ENTITY#7` 为例。前七次构造不受这一条预约影响。第八次构造取得与 `new Random(123L)` 一致的初始状态，实体构造过程就会使用它生成 UUID。后续调用沿用这个对象的状态。第九次构造照常分配。**构造序号、实体数字 ID、UUID、取样次数是四个不同的量**。客户端副本和随后被丢弃的临时实体也会占用构造序号。

| 接口 | 使用方式 |
| --- | --- |
| `site.reserve(index, seed)` | 预约一次，允许跳号、零种子和负种子。负序号或单例的非零序号抛出 `IllegalArgumentException`，重复或迟到抛出 `IllegalStateException` |
| `site.nextId()` | 查看下次要分配的序号，不占号。其他线程可能在查看后抢先构造，已知序号时应提前预约 |
| `site.lookup(index)` | 取得仍存活的实际对象。尚未创建或已被回收时返回 `null` |
| `site.idOf(random)` | 按对象身份查找，未找到返回 −1。要扫描该来源的存活记录，适合诊断 |
| `RandomSite.named("Entity")` | 通过稳定的 `key` 找到 `RandomSite.ENTITY`。保存脚本时不要依赖枚举排列顺序 |

例如拿到游戏中的 `world` 后，可以用 `RandomSite.WORLD.idOf(world.random)` 核对编号，再在下一次完整启动前的控制方案中写入预约。查询不会推进序列。对查到的对象调用 `nextLong()` 或 `setSeed()` 会改变游戏状态。

[RandomPool](../src/main/java/com/blom2333/determinism/RandomPool.java) 为每个来源保存一个计数器、未兑现的预约表和实例弱引用。各端、各线程共用同一来源的编号。每个来源单独加锁以协调预约和分配，正常取样不经过这把锁。对象被回收后不再占用强引用，旧号永不复用。退出存档不重置编号、未兑现的预约或静态实例。要从相同起点复测，请重新启动游戏，并保持模组、资源、初始存档、玩家身份和进入路径相同。

## 随机数从哪里来

| 受控来源 | 实际共享关系和编号 |
| --- | --- |
| `ITEM#0`、`ITEM_SCATTERER#0` 等 | 每个原版静态字段各持有一个对象。读取同一字段的所有子类都拿到同一个对象 |
| `MATH#0` | 所有接管的 `Math.random()` 共用。粒子与游戏逻辑可能互相推进这条序列 |
| `SHUFFLE#0` | 五处接管的 `Collections.shuffle(list)` 共用。显式传入随机对象的重载继续使用传入值 |
| `WORLD#0`、`WORLD#1` | 第一个 World 先创建用于随机刻坐标初值的临时对象，再创建 `world.random`。后续 World 继续编号，包含各维度与客户端世界 |
| `DEFAULT_OPTIONS` | 留空世界种子时的候选值来自随机实例的 `nextLong()`。预约值是构造参数，地图种子还需经过这一步取样 |
| `PARTICLE`、`WEIGHTED_SOUND_SET` | 每个粒子或加权音效集合按实际构造顺序编号。同名音效重载后新建的对象另占一个号 |
| `CHUNK_RANDOM`、`CLIENT_DISPLAY` | 分别控制无参 ChunkRandom 和客户端方块展示逻辑刻中新建的对象 |
| `ATTRIBUTE_RANDOM`、`LOOT_UUID#0` | 属性修饰符保留原本每线程一个实例的关系，所有线程在同一来源内领号。战利品属性 UUID 另有一个共享实例 |

### 从字节码到第一次取值

1. [模组配置](../src/main/resources/fabric.mod.json) 启用[决定性 Mixin](../src/main/resources/tbc.determinism.mixins.json)。[InputTargets](../src/main/java/com/blom2333/mixin/determinism/InputTargets.java) 声明要检查的类，[名字表](../src/main/resources/tbc-inputs.properties) 对齐开发环境和成品包的类名。
2. [InputPlugin.preApply](../src/main/java/com/blom2333/determinism/InputPlugin.java) 在加载目标类时改写指定调用。例如标题界面的 `new Random().nextFloat()` 等价于 `DeterministicSources.createRandom("TitleScreen").nextFloat()`。每次执行这条构造语句时才分配新号。静态字段只在初始化时处理，读取字段不会再换对象。插件只作用于列明的 Minecraft 调用点，全局 JDK 和其他模组不受这张表管辖。
3. [DeterministicSources](../src/main/java/com/blom2333/determinism/DeterministicSources.java) 查找来源，转给 `RandomPool.create`。命中预约就直接使用。未命中才运行 `DeterminismControl.seed(site, instance, suggested)`。默认建议值由根种子、来源键和序号计算。结构方块和结构放置里原先使用计时器的两个分支改用逻辑毫秒作建议值。
4. 普通构造直接调用 `new Random(seed)`。无参 `ChunkRandom` 在父类构造完成后设置种子。[MixinClientWorld](../src/main/java/com/blom2333/mixin/determinism/MixinClientWorld.java) 在 `doRandomBlockDisplayTicks` 保存新对象时设置种子，保留 Sodium 的构造替换。两者都在第一次游戏取值前生效。不同模组提供的随机算法仍可能不同。

原版由世界种子、坐标等显式决定的 `Random(long)` 不占上述编号，原版后续的 `setSeed` 也会照常执行。若算法在第一次取样前就重设种子，预约的初值可能没有可见效果。登录挑战、令牌、网络密钥等保持原样。

### 为什么洗牌要先排序

[GameShuffle](../src/main/java/com/blom2333/determinism/GameShuffle.java) 对区块按打包坐标、实体选择器按数字 ID、客户端维度按注册键排序。室内闲逛保留坐标流顺序，单人服玩家采样至多一人。之后统一调用 `Collections.shuffle(list, RANDOM)`。

假设取样决定交换下标 0 和 1，输入 `[A,B]` 和 `[B,A]` 会产生相反结果。区块顺序一旦改变，先刷怪的区块就可能先消费世界随机数，进而改变实体的构造顺序。所以排查 `ENTITY#7` 错位时，要往前核对区块列表和之前所有共用 `SHUFFLE#0` 的洗牌，包括列表长度。

## 逻辑刻、渲染与区块

[MixinClientClock](../src/main/java/com/blom2333/mixin/determinism/MixinClientClock.java) 在本地配对期间根据 `TickGate` 决定要执行的逻辑刻数和任务处理时机。[ClientInterpolation](../src/main/java/com/blom2333/determinism/ClientInterpolation.java) 保留原版 `beginRenderTick` 测出的真实帧时长，按本帧执行的客户端逻辑刻数修正插值。模组不规定一刻画几帧，也不会为等待服务端而跳过渲染。实际 FPS 仍受游戏选项、垂直同步和机器性能影响。

### 为什么插值要跟随逻辑刻

假设玩家从 X=10 移到 X=11，`tickDelta` 为 0.9 时相机位于 X=10.9。再过 10 毫秒（0.2 刻），原版计时器会返回 1 刻并把插值变为 0.1。如果此时还没收到服务端交接，客户端实际执行 0 刻，前后位置仍是 10 和 11。直接使用 0.1 就会把相机拉回 X=10.1。其他实体的渲染位置也受同一插值影响。

配对期间、世界未暂停时，每帧使用 `clamp(上一帧插值 + 本帧时长（以刻为单位） − 本帧执行的刻数, 0, 1)`。上例中等待时最多走到 X=11，若本帧执行了 1 刻且玩家继续匀速移动，则新位置对是 11 和 12，画到 X=11.1。暂停时保持原插值。长时间没有新状态时画面会停在当前坐标。渲染进度不决定逻辑刻数。

物品、方块模型、活塞、下落方块渲染和区块网格重建中的临时随机实例留给原版，不分配受控编号。时钟、指南针模型条件中的渲染随机调用也不推进 `MATH#0`。仍然接管常驻渲染器在构造时创建的对象、标题界面、粒子、音效以及按逻辑刻更新的光照贴图等来源。**控制初始化不保证每帧的画面一致**。

### 单人世界如何交接

[MixinConnection](../src/main/java/com/blom2333/mixin/determinism/MixinConnection.java) 保存本地客户端通道，[MixinLogin](../src/main/java/com/blom2333/mixin/determinism/MixinLogin.java) 在本地 Hello 后取得服务端通道。[LocalSession](../src/main/java/com/blom2333/determinism/LocalSession.java) 使用 [TickGate](../src/main/java/com/blom2333/determinism/TickGate.java) 协调双方。以下以未暂停、默认每轮一个客户端刻为例。

```mermaid
sequenceDiagram
    participant S as 内置服
    participant N as 两端 Netty 队列
    participant C as 客户端
    S->>S: 推进区块任务，执行世界刻 N，等待交接时间
    S->>N: offer(1)，在发包任务之后排入标记
    N-->>C: 服务端队列到客户端队列，允许领取
    C->>C: claim，按序提交网络包，处理任务，执行客户端刻，渲染
    opt 视距扩大或慢刻收到完整区块，且数据已到齐
        C->>C: 继续渲染，等待当前视野的网格构建和上传
    end
    C->>N: 最后一帧结束时 complete，反向排入确认
    N-->>S: 解除 await
    S->>S: 处理待办，开始世界刻 N+1
    C->>C: 未领到下一轮时继续渲染，执行零个逻辑刻
```

`claim()` 返回 −1 表示尚未领到本轮，玩家和世界都不执行客户端逻辑刻。返回 0 表示领到一轮，仍需处理网络包并在帧末确认。[MixinNetworkThread](../src/main/java/com/blom2333/mixin/determinism/MixinNetworkThread.java) 暂存通过 `NetworkThreadUtils` 切换到客户端主线程的包，领取本轮时依次放回原版队列。其余客户端任务每帧照常处理。没有本地配对时沿用原版计时。

[MixinIntegratedServer](../src/main/java/com/blom2333/mixin/determinism/MixinIntegratedServer.java) 在本地登录前限制世界推进。单人开放局域网启用作弊时仍维持配对。检测到第二位玩家后解除本次连接的配对，以免其他玩家被主机渲染速度拖慢。

### 转动视角和卡顿提示

- [MixinMouse](../src/main/java/com/blom2333/mixin/determinism/MixinMouse.java) 在普通游戏视角下复用原版累计的鼠标位移。即使这帧没有逻辑刻，渲染循环仍会更新视角。有逻辑刻时先应用位移，再进行瞄准和移动。菜单和电影视角保留原版逐事件更新方式。
- [MixinServer](../src/main/java/com/blom2333/mixin/determinism/MixinServer.java) 在向客户端交付结果前按 50 毫秒节奏等待。若区块生成等工作导致交付超时，则从实际交付时间重新计时。已执行的逻辑刻照常交付，卡顿经过的现实时间不会累积成需要连续补跑的刻。
- 在游戏画面中，距离上次领取达到 `TickGate.STALL_MS`（默认 80 毫秒）时，屏幕中央提示“正在加载…”，英文界面显示“Loading…”。隐藏 HUD 后仍可见。等待超时时丢弃这段时间内的普通鼠标视角增量，恢复后不会突然转头。提示也可标出其他原因造成的慢刻，无法判断具体是哪一个区块。暂停、打开界面和资源加载遮罩期间不显示。若渲染线程本身阻塞，只能在恢复绘制时补显示提示。

### 调大视距后，Loading 何时结束

区块数据到达客户端后，渲染器还要根据相机视野选出可见区块段，构建网格并上传。原版按帧分配时间，本机 Sodium v2 的普通构建预算为工作线程数的两倍减去排队数量。12 个线程、空队列时一轮预算为 24 个区块段。处理完一批还可能发现更远的可见区块段。提高算力能缩短耗时，仍有分批调度和多帧依赖。

[TerrainWarmup](../src/main/java/com/blom2333/determinism/TerrainWarmup.java) 在同一世界调大视距时启动。[MixinTerrainPackets](../src/main/java/com/blom2333/mixin/determinism/MixinTerrainPackets.java) 也会在慢刻收到完整区块包时启动这段等待。

1. **等数据。** 保持原有包顺序和逻辑刻交接。检查玩家周围半径 `max(2, 客户端视距 − 1)` 内的真实区块缓存。缺数据时继续确认本轮，让服务端有机会生成并发送下一批。连续 10 轮仍不齐时放弃本次等待。
2. **等画面。** 数据齐全后暂缓确认当前逻辑刻。客户端继续渲染和处理任务，服务端等候确认，玩家和实体不额外走刻。Loading 期间可以看到网格逐批出现，剪掉有提示的画面就能保留完成后的视野。
3. **恢复。** 连续 3 帧光照和渲染队列空闲、没有检测到构建或上传活动时解除等待。[原版构建器注入](../src/main/java/com/blom2333/mixin/determinism/MixinTerrainBuilder.java) 检查缓冲区占用及上传，[Sodium v2 注入](../src/main/java/com/blom2333/mixin/determinism/MixinSodiumTerrainBuilder.java) 跟踪工作线程的构建结果和上传，避免任务刚出队就被算作完成。构建阶段最多等待 15 秒，打开菜单、切换世界或断开连接可中断等待。

这个判断只覆盖当前相机视野。转身后新露出的区域、被遮挡的区块或超时后的剩余工作仍可能继续构建。无需锁帧，也不强制生成额外区块。

### 区块加载如何维持顺序

- [MixinTickets](../src/main/java/com/blom2333/mixin/determinism/MixinTickets.java) 将待更新的区块持有者按 `ticketPriority` 排序，同优先级再按打包坐标排序。[MixinChunkStorage](../src/main/java/com/blom2333/mixin/determinism/MixinChunkStorage.java) 把会改变状态的生成与光照任务交给区块主线程执行器。
- [ChunkReads](../src/main/java/com/blom2333/determinism/ChunkReads.java) 用两个后台线程预读原始区块 NBT，每个存储最多保留 256 个待取结果。即使 B 先读完，主线程先请求 A 就等 A。写入前使旧预读失效，关闭时等待读取结束。
- [MixinServer](../src/main/java/com/blom2333/mixin/determinism/MixinServer.java) 在每刻开始时按维度推进队列。`chunkTasks` 默认允许处理至空，同步请求仍会推进其依赖。POI 和卸载不再以剩余真实时间决定是否工作。大量新区块生成仍可能导致长刻。

## 控制其余输入

[DeterminismControl](../src/main/java/com/blom2333/determinism/DeterminismControl.java) 还可以按规则处理未预约实例、设置时间和调度。以下示例让空白世界种子使用固定的随机实例初值，并让游戏从万圣节零点开始计时。

```java
DeterministicSources.install(new DeterminismControl() {
    @Override public long seed(RandomSite site, long instance, long suggested) {
        return site == RandomSite.DEFAULT_OPTIONS ? 123L : suggested;
    }

    @Override public long epochMillis(String side, long tick) {
        return 972950400000L + tick * 50L; // 2000-10-31 UTC
    }
});
```

`install` 替换全局规则，保留已有预约和已构造的对象。回调可能在不同线程、来源锁内执行，应只依赖参数与不可变配置，避免在回调中申请新实例或等待其他线程。

默认 `elapsedMillis` 每逻辑刻增加 50 毫秒，`epochMillis` 从 2000-01-02 UTC 起算。日期覆盖万圣节生物、标语和圣诞箱子等。计时覆盖部分寻路、移动世界边界、结构默认种子和动画。系统时钟仍负责实际等待和限速。`clientTicks` 可指定每轮 0 至 10 个客户端逻辑刻，默认 1。线程本地状态保存逻辑时间和数字实体编号，创建服务端世界时重建服务端上下文，随机实例编号独立延续。

## 验证和排查

```powershell
.\gradlew.bat --offline build
.\gradlew.bat --offline "-Dtbc.terrain=true" determinismTest
```

[测试入口](../src/determinismTest/java/com/blom2333/test/DeterminismTest.java) 在图形窗口打开前运行。Gradle 的 `determinismReference` 与 `determinismTest` 各自启动一个 Fabric Knot 进程，避免第一次运行消耗的静态随机状态污染第二次。默认测试平坦世界，第二条命令测试普通地形。记录保存在 `build/determinism-test` 下的 `flat-reference.txt`、`flat-<JDK>.txt` 或对应的 `terrain-` 文件中。

- [Fixture](../src/determinismTest/java/com/blom2333/test/Fixture.java) 让两次运行分别模拟有、无剩余时间，比较 16 刻内区块加载顺序、实体数字 ID、UUID、坐标和速度的原始位、掉落数量、世界时间、随机采样及发包计数。测试本身会在相同位置取样。
- [ClientSourcesTest](../src/determinismTest/java/com/blom2333/test/ClientSourcesTest.java) 检查标题彩蛋、粒子、共享 `Math.random`、物品静态字段以及 64 次加权音效选择。其他用例覆盖提前预约、重复和迟到拒绝、跨线程编号、显式种子、共享洗牌、万圣节标语和世界边界计时。
- [TerrainWarmupTest](../src/determinismTest/java/com/blom2333/test/TerrainWarmupTest.java) 检查渲染注入点，模拟工作线程未完成、延后上传、缺包、菜单中断和超时。Fixture 在 16 刻记录完成后单独扩大服务端视距，用实际发出的完整区块包核对目标范围。无窗口测试不执行真实 GPU 绘制。
- [TransportTest](../src/determinismTest/java/com/blom2333/test/TransportTest.java) 验证 256 轮本地 Netty 通道交接，模拟单人开放局域网和 500 毫秒卡顿，检查客户端停刻、恢复时的交接与包顺序、超时提示条件和服务端计时重置。
- [InterpolationTest](../src/determinismTest/java/com/blom2333/test/InterpolationTest.java) 用游戏的 `Camera` 跟随匀速移动的测试实体，模拟 30、60、120、144、240 FPS 和相差 18 毫秒的两条时间线。对比修复前后的倒退帧数，检查稳定后的逐帧位移，并覆盖延迟交接、零刻、暂停、多刻和恢复原版计时。

本次在 JDK 21 上得到以下结果。每行比较同一环境下的两次启动。区块数取最后一刻，包数为模拟玩家收到的累计发包调用次数。

| 环境 | 区块数 | 包数 | 16 刻记录 |
| --- | ---: | ---: | --- |
| 平坦 | 25 | 77 | 一致 |
| 普通地形 | 441 | 304 | 一致 |
| 平坦，额外加载本机 `run/mods` 中的 Sodium v2、Lithium 0.6.6 等 | 25 | 77 | 一致 |

出现分歧时先比较第一处不同。序号错位就查 `RandomPool.create` 的来源、构造顺序和调用栈。编号正确再对照实际种子、后续重设、共享实例的取样顺序与参数。区块列表不同则先查票据与加载记录。两端相差一刻时检查 `offer → claim → complete → await 返回`。

**仍有风险**。锁保证编号不重复，无法保证并发竞争者每次都按相同顺序获得编号。异步资源加载、额外实体构造、不同帧率下共享对象的取样顺序和其他模组都可能使结果分叉。无窗口测试没有覆盖实际 FPS、完整登录、暂停、重生、跨维度、长时间运行、每个包的内容或全部 NBT，也无法证明跨机器、逐像素或逐采样一致。
