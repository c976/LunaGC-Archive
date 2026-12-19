# 2026-12-01 公开问题修复与复测

代码基线：AstaPS `2f959383`，客户端目标版本 7.2.0。
本轮没有运行游戏客户端，下面的服务端测试通过不代表已验证游戏帧率或所有任务流程。

## 本轮修改

### #270：新配置默认关闭任务

`server.game.gameOptions.questing.enabled` 默认值改为 `true`。
大世界脚本原本已默认开启；`triggerAllOnLogin` 仍默认关闭，避免登录时批量接取任务。
原有新账号初始化和序章引导继续使用 `QuestManager.onPlayerBorn()`。

旧配置中显式写入的 `false` 会保留。先停服，修改实际运行目录的 `config.json`，确认：

```json
{
  "server": {
    "game": {
      "enableScriptInBigWorld": true,
      "gameOptions": {
        "questing": {
          "enabled": true,
          "triggerAllOnLogin": false
        }
      }
    }
  }
}
```

以上仅展示相关配置片段，不要用它覆盖完整文件。
Docker 的文件位于 `docker_volumes/astaps-run/config.json`。修改后重启。
先用新账号检查序章初始化；本轮不会自动重写旧账号已保存的任务状态。

### #283：治疗时掉至约 1 FPS，尚待客户端确认

已从资源确认 `Avatar_Vodyanitsa_ElementalArt_Heal_Handler` 的治疗动作明确指定
`target: CurLocalAvatar`。专武 `Weapon_Bludnye` 也有 `onBeingHealed` 回调。
因此应以“缺血、实际受到治疗”作为复现条件，不能仅在满血时开 E 验收。

已修复可直接证明的服务端问题：

- `HealHP` 先解析动作声明的目标，再执行治疗和生命之契判断。后台施法者的动作不会因
  外层条件动作仍传入施法者，就误治疗施法者；命名目标也允许传入空的原始目标。
- 治疗标签从动作传入通知。7.2 通知的 `heal_tag` 使用字段 2，`is_mute` 使用字段 13。
- 此动作的治疗通知仅广播到目标所在场景，避免其他场景收到不存在的实体事件。
- 满血无实际回血时仍不发送普通治疗事件；没有关闭专武或删除治疗回调。

**掉帧问题不能在本轮宣布完整修复。** `EvtBeingHealedNotify` 的两个浮点字段仍停放在
20001/20003。7.2 参考协议能确认真实浮点槽位是 9 和 12，但不能仅凭类型确定哪一个是
请求治疗量、哪一个是实际回血量。本轮没有猜测这两项，客户端仍可能缺少这两个有效值。

下一步应取得同版本、自己控制的测试会话中的有效治疗通知，选择“请求 1500、实际 500”
这类两值不相等的样本，确认字段 9/12 的对应关系。两值相等的样本不能消除歧义。
取得证据后修改两个字段号，执行 `generateProtocolJava`，补独立 wire 字段断言，再复测帧率。

建议客户端复测矩阵：

1. Vodyanitsa 携带专武、前台角色缺血，开 E；记录恢复到满血前后的 FPS。
2. 相同队伍换普通武器；再分别移除 Qiqi 和 Vesna，比较触发条件。
3. 施法后切换角色，确认恢复的是当前前台角色，后台施法者血量不变。
4. 在接近满血时治疗，区分理论治疗量与实际恢复量；同时检查专武层数是否异常增长。
5. 保留客户端日志、服务端异常和每秒治疗通知数量。当前只有静态链路和服务端回归证据。

## 已核对的既有修复

| Issue | 本轮核对结果 | 验收边界 |
| --- | --- | --- |
| #274 庆云顶卡死 | 资源脚本 `condition_EVENT_GADGET_CREATE_157005` 确实检查 `evt.param1 == 157001`，然后刷新组 133103157 的 suite 1。现有防递归条件与此一致，无需把装置 ID 改为 157005。 | 还需客户端检查三个机关、计时重置和宝箱领取。 |
| #272 试用角色覆盖自有角色 | main 已隔离试用队伍并拒绝持久化试用角色；相关选择回归通过。 | 这不会自动恢复过去已损坏的账号数据。 |
| #271 派蒙/风起地卡任务 | main 已有原生对话完成记录的恢复逻辑，相关回归通过。 | 仅恢复真实存在的对话记录，不伪造对话完成；提前收集神瞳的完整流程仍需实机验证。 |

## 其他开放问题

| Issue | 当前处理方向 |
| --- | --- |
| #223 任务视频 | 协议类型和外部视频密钥表加载已修。仍需要对应客户端版本的真实 `ParentQuestVideoKeys.json`，不能虚构密钥。 |
| #266 角色资源缺失 | 报告者已说明使用了旧资源。先更新匹配资源，本轮不添加人物硬编码。 |
| #253、#245 任务覆盖 | 多个旧缺项已实现，但仍有任务条件/执行器和资源匹配缺口。应针对实际资源表重新运行 `tools/quest-coverage.py`，注册数量不代表能完整通关。 |
| #250 任务命令无结果 | 先排除 #270，再收集具体子任务 ID、状态、服务端日志及任务通知。不能从原报告确定唯一根因。 |
| #247 Windows 构建 | 附件报告展示 Gradle 弃用警告，不含足以定位失败原因的异常栈。本轮 Linux/JDK 21 构建单独验证，不据此声称 Windows 已修。 |
| #112 燃素 | 拾取恢复和同步已有实现；区域、神像/锚点恢复及角色消耗路径仍不完整。 |
| #174 地脉 | main 已有后续修复。仍需对应资源实测战斗、体力扣除、奖励和刷新。 |
| #218、#242 | 包含角色持续伤害、资源及多个旧版综合问题，应按具体角色动作、命令或任务在当前版本分别复现。 |

## 证据与回归

资源来源：[MeChen618/AstaPS-Resource](https://github.com/MeChen618/AstaPS-Resource)。本轮核对文件：

| 文件 | Git blob / SHA-256 |
| --- | --- |
| `BinOutput/Ability/Temp/AvatarAbilities/ConfigAbility_Avatar_Vodyanitsa.json` | SHA-256 `2e525fa7c987da8b5b40173512f25feba3e8c3925ab1eb55c1bd0a9b68a9b273` |
| `BinOutput/Ability/Temp/EquipAbilities/ConfigAbility_Weapon_Catalyst2.json` | SHA-256 `cb05c5f52ea87ccaf708aec1e20489949ceb461697af584c4d08925d74052fae` |
| `Scripts/Scene/3/scene3_group133103157.lua` | Git blob `e304370c70617712d42b56cd97495f45da03eb56` |

7.2 协议参考：`go_proto/7.2.0/deobf-7.2.0.proto` 中 `EvtBeingHealedNotify`。
Android 样本 `libyuanshen.so` SHA-256：
`e6aee61ab16f6eef534360024960f43df64b5705d79e3960d4194164e123a9f2`。
其 CmdID 1642 方法位于 `0x0da7c88c`；原生接收路径 `0x09629844` 读取对象的两个浮点槽位，
这能交叉确认结构，但尚不能独立给两项治疗量赋予可读语义。

49 项定向回归通过，覆盖治疗、生命之契、默认配置、庆云顶、试用角色及原生任务恢复。
完整回归结果：1992 项测试，1985 项通过、7 项跳过、0 失败；协议 Java 严格检查与 JAR 构建通过。
执行命令：

```sh
./gradlew test lintGeneratedProtocolJava jar -PexcludeTags=integration -PskipHandbook=1
```

`integration` 资源审计需要完整外部资源包，不能用最小测试夹具代替。
