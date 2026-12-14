# L4D2 Mod Tool — 后端服务

> 求生之路 2（Left 4 Dead 2）Mod 管理工具箱的服务端，负责 Mod 扫描、VPK 读写、标签索引、快照备份、冲突检测、创意工坊解析与下载等全部业务逻辑。

前端是一个 Tauri 桌面壳（React + TypeScript），只负责界面渲染，所有业务能力都通过本地 HTTP 调用本服务。

- 前端仓库：[l4d2-mod-tool-ui](https://github.com/KongKick/l4d2-mod-tool-ui)
- 开源协议：GPL-3.0

## 界面预览

![Mod 库](docs/images/mod-library.png)

## 功能

| 模块 | 说明 |
| --- | --- |
| Mod 库 | 扫描 `addons`、`addons/workshop`、`addons/disabled` 三处目录，识别同名 `addoninfo.txt`、大小、文件数与启停状态；支持导入 `.vpk` / `.zip`、批量启停、深浅两层标签、鼠标框选与隐藏 |
| VPK 解析 | 纯 Java 实现的 VPK v1 读取器，小端序解析目录树、CRC32 校验与 preload 数据段跳过；同时提供打包器，输出可直接被 Source 引擎读取的单文件 VPK |
| 标签索引 | 标签存本地 SQLite，键为文件名（不区分大小写），Mod 在 `addons` 与 `disabled` 间移动时自动跟随；索引标签优先级高于 VPK 内容自动识别 |
| 快照 | 文件名快照只记录名称与启停状态；完整快照打包 VPK、图片、元数据与 `addonlist.txt`。恢复前必须预览动作清单，存在阻断项时拒绝执行，并自动建立临时备份目录用于回滚 |
| 冲突检测 | 扫描全部 Mod 内部文件路径，找出重复资源并按 Mod 归属聚合，便于定位互相覆盖的内容 |
| 回收站 | 删除的 Mod 先进入回收站，支持还原与彻底清除 |
| 创意工坊 | 解析工坊链接、ID 或合集，获取标题、预览图、文件大小与直链；支持切换工坊数据源与工坊 DNS（系统 / 腾讯 / 阿里 / 自定义），图片和文件下载可走 CDN 优选 IP；下载采用临时文件原子写入，统一命名为 `<工坊ID>.vpk`，进度通过 SSE 实时推送，支持取消与线路降级 |
| 服务器浏览器 | 服务器收藏与最近连接，地址自动规范化（域名 / IPv4 / IPv6 / `steam://`），支持 A2S_INFO 实时查询在线人数、当前地图与延迟 |
| 工具箱 | VPK 解包、VPK 打包、喷漆制作（生成 VTF + VMT）、崩溃转储查看、模型面数统计、问题 Mod 二分查找 |
| 数据目录 | 支持便携模式与自定义数据目录，切换时自动迁移既有数据 |

## 架构

DDD 六模块分层：

```
l4d2_mod_tool-api             对外契约：Service 接口、DTO、统一响应体
l4d2_mod_tool-types           通用能力：枚举、异常、工具类
l4d2_mod_tool-domain          领域层：领域模型、领域服务、VPK 与工坊等领域逻辑
l4d2_mod_tool-infrastructure 基础设施：MyBatis-Plus DAO、SQLite、外部 HTTP 网关
l4d2_mod_tool-trigger         触发器：REST Controller + DTO 转换器
l4d2_mod_tool-app             启动层：Application、配置类、打包入口
```

依赖方向 `app → trigger → domain → types`，`app → infrastructure → domain`。上层可依赖下层，下层不得反向依赖。

领域层按业务域切分：`mod`（含模型面数统计）、`vpk`、`workshop`、`download`、`snapshot`、`conflict`、`server`、`recycle`、`spray`、`maintenance`、`minidump`、`problemScan`、`update`、`agent`、`tagIndexStore`、`cfgStore`、`dataDir`。

## 技术栈

| 组件 | 版本 |
| --- | --- |
| JDK | 17 |
| Spring Boot | 3.4.3 |
| Spring AI | 1.1.8 |
| MyBatis-Plus | 3.5.18 |
| SQLite JDBC | 3.49.1.0 |
| GraalVM Native Image | 可选构建目标 |

数据全部落在本地：SQLite 存配置、标签索引、快照元数据、服务器收藏，默认为 `${user.home}/.l4d2-mod-tool/l4d2.db`，启动时自动建表并维护 `schema_version`。

## 构建与运行

需要 JDK 17 与 Maven 3.9+。

```bash
# 编译安装全部模块
mvn clean install -DskipTests

# 启动服务，默认端口 8091
cd l4d2_mod_tool-app
mvn spring-boot:run
```

健康检查：`GET http://127.0.0.1:8091/api/v1/toolConfig`

### 打包成可执行 jar

```bash
mvn clean package -DskipTests
java -jar l4d2_mod_tool-app/target/l4d2_mod_tool-app.jar
```

### 构建 GraalVM Native Image（可选）

```bash
# 需先安装 GraalVM 并配置 native-image
mvn -Pnative -pl l4d2_mod_tool-app native:compile -DskipTests
```

原生镜像启动到端口就绪约 0.5s，远快于 JVM 模式。若在原生模式下新增本地 JSON 配置 DTO，需要同步在 `NativeHintsConfig` 中补充 Jackson 反射注册，否则配置读取会失败。

## 接口约定

- 统一前缀 `/api/v1`
- 统一响应 `Response{code, info, data}`，成功码 `0000`
- DTO 命名 `XxxRequestDTO` / `XxxResponseDTO`
- 全部接口开启 CORS，供本地前端直接访问

主要资源：`/mods`、`/mods/load-order`、`/snapshots`、`/workshop`、`/downloads`、`/conflicts`、`/servers`、`/recycle`、`/maintenance`、`/dataDir`、`/toolConfig`、`/update`，工具箱接口在 `/tools` 下（`vpk` / `spray` / `minidump` / `model-stats` / `problem-scan`）。

预览图：`GET /api/v1/mods/preview?fileName=xxx.vpk` 直接返回原始 JPEG/PNG/GIF 字节，供详情弹窗按需加载；详情接口在小图时仍返回 base64 `previewImage`，超大图（尤其 native image 无 AWT/ImageIO 时）返回 `previewUrl`。

## 开发约定

1. 领域实体以 `Entity` 结尾，放 `domain.<域>.model.entity`；聚合以 `Aggregate` 结尾；值对象不加 VO 后缀，靠 `valobj` 包名区分。
2. 持久化对象以 `PO` 结尾，只做表字段映射，不含业务行为；Entity 与 PO 之间通过 Repository / Assembler 转换，禁止混用。
3. Controller 只依赖 domain 接口与领域模型，不写业务逻辑；DTO 转换交给 `trigger/http/converter`。
4. 禁止在数据库事务中执行 VPK 解析、文件移动、网络下载等耗时操作。
5. 所有文本文件读写统一 UTF-8。
6. SQLite 连接池固定为 1，避免单写者模型下的 SQLITE_BUSY。

## 关于

本项目的功能设计与部分二进制格式细节参考了开源项目 [LytVPK](https://github.com/LaoYutang/lytvpk)，喷漆工具的 VTF 编码逻辑参考了 [VTF-Editor](https://github.com/Mishcatt/VTF-Editor)（均为 GPL-3.0）。代码为 Java 独立实现。

## 许可证

[GNU General Public License v3.0](LICENSE)
