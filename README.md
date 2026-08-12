# GT Recipe GUI (gtrecipegui)

一个基于 **ModularUI** 的 Minecraft 1.12.2 **GTCEu 客户端配方生成器**。
用图形化界面配置机器配方，一键生成 **CraftTweaker (ZenScript)** 或 **GroovyScript** 配方代码并复制到剪贴板。

## 功能

- **机器列表**：左侧列出全部 GTCEu 配方机器，支持中文/英文名称搜索、分页、就地刷新（不重开 GUI）
- **槽位配置**：物品/流体槽支持 HEI/JEI 拖入、左键放光标物品、右键放 1 个、滚轮调数量
- **数量弹窗**：鼠标中键打开，可设置数量、矿辞（自动转换 + 开/关）、不消耗、概率输出 (‰)
- **参数行**：EU/t 电压下拉（ULV~MAX + 自定义）、时长自动换算（t/s，1s=20t）、电路
- **机器专属**：高炉类温度、聚变启动 EU、任意机器维度限制（GrS）
- **输出**：ZenScript / GroovyScript 切换；超净间 / 无菌超净间；装配线研究数据（扫描仪 / 研究站、数据物品、CWUt/EUt）

## 按键 / 命令

| 按键 | 说明 |
| --- | --- |
| `Y` | 打开配方编辑器 |
| `/gtrc` | 命令同样可打开 |

## 使用说明

1. 按 `Y` 打开 GUI
2. 左侧搜索并选择机器
3. 向右侧槽位拖入物品/流体，鼠标中键设置数量与选项
4. 设置 EU/t、时长、电路等参数
5. 切换 ZenScript / GroovyScript 输出
6. 点「复制代码到剪贴板」，粘贴到脚本文件
7. GroovyScript 放入 `groovy/postInit/`，CraftTweaker 放入 `scripts/`

## 依赖

- Minecraft 1.12.2（Forge / Cleanroom Loader）
- [GTCEu (GregTech CEu)](https://github.com/GregTechCEu/GregTech) — LGPL-3.0
- [ModularUI](https://github.com/CleanroomMC/ModularUI) — LGPL-3.0
- 可选：CraftTweaker / GroovyScript / HadEnoughItems (HEI) / JEI

## 构建

在 `gtrecipegui` 目录下执行：

```bash
./gradlew.bat build
```

产物：`build/libs/gtrecipegui-1.0.0.jar`

编译依赖：将 `gregtech-2.8.10-beta.jar`、`modularui-3.1.6.jar`、`HadEnoughItems-4.32.0.jar` 放入 `libs/` 目录。

## 许可证

本项目以 **GNU Lesser General Public License v3.0 (LGPL-3.0)** 发布，与依赖 GTCEu / ModularUI 的许可证一致。
