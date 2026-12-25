package net.kick.bis.infrastructure.dao;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 数据库初始化器：建表、补齐/迁移审计列并写入 schema 版本。
 *
 * <p>使用 ApplicationRunner 而不是 @PostConstruct，避免 spring.main.lazy-initialization=true 时不被触发。
 * DDL 用 JdbcTemplate 直接执行，native 下不依赖 schema.sql 资源收集。
 * 所有语句可重复执行：建表用 IF NOT EXISTS，加列/删列前先用 PRAGMA 检查。
 */
@Slf4j
@Component
@Order(0)
public class DatabaseInitializer implements ApplicationRunner {

    private static final int SCHEMA_VERSION = 26;

    private static final List<String> TABLES = List.of(
            "mod_tag", "mod_tag_secondary", "app_config", "server", "recent_server",
            "problem_scan_session", "problem_scan_item", "mod_meta", "snapshot",
            "recycle_item", "mod_identity", "download_task", "watch_later", "ai_agent_config",
            "ai_chat_session", "ai_chat_turn", "ai_chat_tool_backup");

    /**
     * 只有这 4 张表历史上用过 created_at / updated_at 作为审计列。
     *
     * <p>problem_scan_session.updated_at 是业务字段，绝不能参与旧列迁移。
     */
    private static final List<String> LEGACY_TIME_TABLES = List.of(
            "mod_tag", "app_config", "server", "recent_server");

    /**
     * 需要维护 DDL 注释的业务表。
     *
     * <p>不含 schema_version：它是纯技术表，且重建会打断版本写入。
     * 不含已废弃的 workshop_task：下载功能已迁到 download_task，旧表只读一次做迁移。
     */
    private static final List<String> ALL_TABLES = List.of(
            "mod_tag", "mod_tag_secondary", "app_config", "server", "recent_server",
            "problem_scan_session", "problem_scan_item", "mod_meta", "snapshot",
            "recycle_item", "mod_identity", "download_task", "watch_later", "ai_agent_config",
            "ai_model_provider", "ai_model",
            "ai_chat_session", "ai_chat_event", "ai_chat_turn", "ai_chat_tool_backup");

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Override
    public void run(ApplicationArguments args) {
        initSchema();
    }

    private void initSchema() {
        createTables();
        ensureColumns();
        restoreBusinessTimeColumns();
        migrateLegacyTimeColumns();
        migrateSecondaryTags();
        migrateModIdentityPrimaryKey();
        migrateWorkshopDownloads();

        refreshTableComments();
        insertSchemaVersion();
        log.info("SQLite schema ready, version={}", SCHEMA_VERSION);
    }

    /** 全新建库时的完整表结构；已存在的表不会被改动（改注释需重建表） */
    private void createTables() {
        jdbcTemplate.execute("""
                -- Mod 一级标签表：一个 VPK 文件对应一行
                CREATE TABLE IF NOT EXISTS mod_tag (
                    file_name TEXT PRIMARY KEY,          -- VPK 文件名（小写，含扩展名）
                    primary_tag TEXT,                    -- 一级标签：地图 / 人物 / 武器 / 其他
                    hidden BIT NOT NULL DEFAULT 0,       -- 是否隐藏：1 隐藏（仅列表折叠，不影响游戏加载）
                    create_time TEXT,                    -- 创建时间（ISO-8601）
                    update_time TEXT,                    -- 最后更新时间（ISO-8601）
                    deleted BIT NOT NULL DEFAULT 0       -- 逻辑删除：0 未删除，1 已删除
                )
                """);
        jdbcTemplate.execute("""
                -- Mod 二级标签表：一个 Mod 的每个二级标签占一行，按 sort_no 排序
                CREATE TABLE IF NOT EXISTS mod_tag_secondary (
                    file_name TEXT NOT NULL,             -- 所属 Mod 文件名（小写，关联 mod_tag.file_name）
                    tag TEXT NOT NULL,                   -- 二级标签值（角色名、武器类型、战役名等）
                    sort_no INTEGER NOT NULL DEFAULT 0,  -- 展示顺序，从 0 开始
                    create_time TEXT,                    -- 创建时间（ISO-8601）
                    update_time TEXT,                    -- 最后更新时间（ISO-8601）
                    deleted BIT NOT NULL DEFAULT 0,      -- 逻辑删除：0 未删除，1 已删除
                    PRIMARY KEY (file_name, tag)         -- 同一 Mod 下标签不重复
                )
                """);
        jdbcTemplate.execute("""
                CREATE INDEX IF NOT EXISTS idx_mod_tag_secondary_tag
                    ON mod_tag_secondary(tag)
                """);
        jdbcTemplate.execute("""
                -- 应用配置表：键值对结构，新增配置项无需改表
                CREATE TABLE IF NOT EXISTS app_config (
                    config_key TEXT PRIMARY KEY,         -- 配置键（如 addon_dir）
                    config_value TEXT,                   -- 配置值（统一按字符串存储）
                    create_time TEXT,                    -- 创建时间（ISO-8601）
                    update_time TEXT,                    -- 最后更新时间（ISO-8601）
                    deleted BIT NOT NULL DEFAULT 0       -- 逻辑删除：0 未删除，1 已删除
                )
                """);
        jdbcTemplate.execute("""
                -- 收藏服务器表
                CREATE TABLE IF NOT EXISTS server (
                    id TEXT PRIMARY KEY,                 -- 记录 ID（UUID）
                    name TEXT,                           -- 显示名称
                    address TEXT,                        -- 规范化后的地址 host:port
                    weight INTEGER,                      -- 排序权重，越大越靠前
                    create_time TEXT,                    -- 创建时间（ISO-8601）
                    update_time TEXT,                    -- 最后更新时间（ISO-8601）
                    deleted BIT NOT NULL DEFAULT 0       -- 逻辑删除：0 未删除，1 已删除
                )
                """);
        jdbcTemplate.execute("""
                -- 最近连接服务器表：地址为主键，大小写不敏感去重
                CREATE TABLE IF NOT EXISTS recent_server (
                    address TEXT PRIMARY KEY COLLATE NOCASE, -- 规范化地址 host:port（忽略大小写）
                    name TEXT,                               -- 显示名称
                    last_connected_at INTEGER,               -- 最近连接时间，epoch 毫秒
                    create_time TEXT,                        -- 创建时间（ISO-8601）
                    update_time TEXT,                        -- 最后更新时间（ISO-8601）
                    deleted BIT NOT NULL DEFAULT 0           -- 逻辑删除：0 未删除，1 已删除
                )
                """);
        jdbcTemplate.execute("""
                -- 问题 Mod 排查会话主表：全局唯一会话，主键固定为 current
                CREATE TABLE IF NOT EXISTS problem_scan_session (
                    session_id TEXT PRIMARY KEY,           -- 会话 ID，固定为 current
                    status TEXT,                           -- 状态：none / active / found / restored
                    root_dir TEXT,                         -- 会话绑定的 addons 根目录绝对路径
                    round INTEGER,                         -- 当前二分轮次，从 1 开始
                    suspicious_file_name TEXT,             -- 定位到的可疑 Mod 文件名
                    message TEXT,                          -- 面向用户的提示信息
                    started_at TEXT,                       -- 会话开始时间（ISO-8601）
                    updated_at TEXT,                       -- 最近一次状态变更时间（ISO-8601）
                    create_time TEXT,                      -- 创建时间（ISO-8601，审计字段）
                    update_time TEXT,                      -- 最后更新时间（ISO-8601，审计字段）
                    deleted BIT NOT NULL DEFAULT 0         -- 逻辑删除：0 未删除，1 已删除
                )
                """);
        jdbcTemplate.execute("""
                -- 问题 Mod 排查明细表：同一文件可在不同集合中各占一行
                CREATE TABLE IF NOT EXISTS problem_scan_item (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,  -- 自增主键
                    session_id TEXT NOT NULL,              -- 所属会话 ID（固定为 current）
                    list_type TEXT NOT NULL,               -- 集合类型：original_enabled / current_candidates / current_disabled / current_enabled / applied_disabled / suspicious
                    sort_no INTEGER NOT NULL DEFAULT 0,    -- 集合内顺序，从 0 开始
                    file_name TEXT,                        -- .vpk 文件名（含扩展名）
                    file_path TEXT,                        -- 文件绝对路径
                    size_bytes INTEGER,                    -- 文件大小，单位字节
                    last_modified INTEGER,                 -- 最后修改时间，epoch 毫秒
                    title TEXT,                            -- Mod 标题
                    primary_tag TEXT,                      -- 一级标签（排查时的快照值）
                    secondary_tags TEXT,                   -- 二级标签，JSON 数组字符串（不参与查询）
                    create_time TEXT,                      -- 创建时间（ISO-8601）
                    update_time TEXT,                      -- 最后更新时间（ISO-8601）
                    deleted BIT NOT NULL DEFAULT 0         -- 逻辑删除：0 未删除，1 已删除
                )
                """);
        jdbcTemplate.execute("""
                CREATE INDEX IF NOT EXISTS idx_problem_scan_item_session
                    ON problem_scan_item(session_id, list_type)
                """);
        jdbcTemplate.execute("""
                -- Mod 元数据缓存表：缓存 VPK 解析结果，避免列表接口反复打开 VPK
                CREATE TABLE IF NOT EXISTS mod_meta (
                    file_name TEXT PRIMARY KEY,             -- VPK 文件名（小写，含扩展名）
                    file_path TEXT,                         -- VPK 文件当前绝对路径（随启停移动刷新）
                    size_bytes INTEGER,                     -- 解析时文件字节数（缓存有效性校验）
                    last_modified INTEGER,                  -- 解析时最后修改时间 epoch 毫秒（缓存有效性校验）
                    vpk_version INTEGER,                    -- VPK 格式版本（1/2）
                    file_count INTEGER,                     -- VPK 内部文件条目数，解析失败为 -1
                    primary_tag TEXT,                       -- 一级标签
                    secondary_tags TEXT,                    -- 二级标签，JSON 数组字符串
                    title TEXT,                             -- addoninfo 中的 Mod 名称
                    author TEXT,                            -- 作者
                    version TEXT,                           -- 版本
                    description TEXT,                       -- 描述
                    parse_error TEXT,                       -- 解析失败原因，成功时为 NULL
                    disabled BIT NOT NULL DEFAULT 0,        -- 是否禁用：1 位于 addons/disabled（游戏不加载），0 启用
                    create_time TEXT,                       -- 创建时间（ISO-8601）
                    update_time TEXT,                       -- 最后更新时间（ISO-8601）
                    deleted BIT NOT NULL DEFAULT 0          -- 逻辑删除：0 未删除，1 已删除
                )
                """);
        jdbcTemplate.execute("""
                -- 快照索引表：只索引 manifest 摘要，payload.zip 等文件仍在快照目录
                CREATE TABLE IF NOT EXISTS snapshot (
                    id TEXT PRIMARY KEY,                    -- 快照 ID（快照目录名）
                    name TEXT,                              -- 用户可见名称
                    type TEXT,                              -- 类型：filename（仅文件名）/ full（完整备份）
                    created_at TEXT,                        -- manifest 中的创建时间（ISO-8601）
                    source_root TEXT,                       -- 创建快照时的 addons 根目录
                    item_count INTEGER,                     -- 快照记录的 .vpk 条目数
                    total_bytes INTEGER,                    -- 快照目录占用空间（含 payload.zip），单位字节
                    directory TEXT,                         -- 快照目录绝对路径
                    has_addon_list BIT,                     -- 是否包含 addonlist.txt 快照
                    create_time TEXT,                       -- 创建时间（ISO-8601）
                    update_time TEXT,                       -- 最后更新时间（ISO-8601）
                    deleted BIT NOT NULL DEFAULT 0          -- 逻辑删除：0 未删除，1 已删除
                )
                """);
        jdbcTemplate.execute("""
                -- 回收站索引表：条目本体在回收站目录，本表只做列表索引
                CREATE TABLE IF NOT EXISTS recycle_item (
                    id TEXT PRIMARY KEY,                    -- 条目 ID（时间戳+随机串），也是回收站内目录名
                    kind TEXT NOT NULL,                     -- 类型：mod / snapshot / backup
                    title TEXT,                             -- 展示名称（Mod 标题或快照名称）
                    original_name TEXT,                     -- 原始文件名或快照 ID
                    original_path TEXT,                     -- 原始绝对路径
                    original_location TEXT,                 -- Mod 原位置：root / disabled / workshop；快照为 NULL
                    original_root TEXT,                     -- 原 addons 根目录
                    size_bytes INTEGER,                     -- 条目占用空间，单位字节
                    file_count INTEGER,                     -- 条目内文件数
                    payload_dir TEXT NOT NULL,              -- 回收站内目录绝对路径
                    meta_json TEXT,                         -- 小体积元数据快照（标签/隐藏/addonlist 位次）
                    deleted_at TEXT NOT NULL,               -- 移入回收站时间（ISO-8601）
                    create_time TEXT,                       -- 创建时间（ISO-8601）
                    update_time TEXT,                       -- 最后更新时间（ISO-8601）
                    deleted BIT NOT NULL DEFAULT 0          -- 逻辑删除：0 未删除，1 已删除
                )
                """);
        jdbcTemplate.execute("""
                CREATE INDEX IF NOT EXISTS idx_recycle_item_deleted_at
                    ON recycle_item(deleted_at)
                """);
        jdbcTemplate.execute("""
                -- Mod 文件身份表：用文件系统身份识别 Mod，文件名被外部改动后仍能认回同一个 VPK
                -- 用自增主键而不是 identity_key：多个文件可能大小/创建时间/修改时间完全一致
                -- （如分段音频包），身份键不唯一，必须允许并存，否则会互相当成「改名」
                CREATE TABLE IF NOT EXISTS mod_identity (
                    id INTEGER PRIMARY KEY AUTOINCREMENT, -- 自增主键，仅用于定位行
                    identity_key TEXT NOT NULL,             -- 身份键：k:fileKey 或 f:size:creationTime:lastModified
                    file_name TEXT NOT NULL,                -- 上次扫描到的文件名（保留原始大小写）
                    file_key TEXT,                          -- 文件系统 fileKey（NTFS 为卷序列号+文件索引），不支持时为空
                    file_path TEXT,                         -- 上次扫描到的绝对路径
                    size_bytes INTEGER,                     -- 上次扫描到的字节数
                    last_modified INTEGER,                  -- 上次扫描到的最后修改时间 epoch 毫秒
                    creation_time INTEGER,                  -- 文件创建时间 epoch 毫秒（改名与同卷移动不变）
                    create_time TEXT,                       -- 创建时间（ISO-8601）
                    update_time TEXT,                       -- 最后更新时间（ISO-8601）
                    deleted BIT NOT NULL DEFAULT 0          -- 逻辑删除：0 未删除，1 已删除
                )
                """);
        jdbcTemplate.execute("""
                -- 通用下载任务表：下载管理公共模块，source 区分来源（工坊 / 直链 / 其他）
                CREATE TABLE IF NOT EXISTS download_task (
                    id TEXT PRIMARY KEY,                   -- 任务 ID（时间戳-序号）
                    source TEXT,                           -- 来源类型：workshop / direct / other
                    source_id TEXT,                        -- 来源内标识（工坊物品 ID、资源 ID 等）
                    title TEXT,                            -- 展示标题
                    file_url TEXT,                         -- 下载直链
                    filename TEXT,                         -- 落盘文件名（含扩展名）
                    save_dir TEXT,                         -- 目标目录绝对路径
                    file_path TEXT,                        -- 下载完成后的绝对路径
                    file_last_modified INTEGER,            -- 下载完成时文件最后修改时间 epoch 毫秒（改名后指纹匹配用）
                    expected_size INTEGER,                 -- 来源声明的文件大小，未知为 0
                    cleanup_pattern TEXT,                  -- 成功后清理同目录旧文件的通配符
                    status TEXT,                           -- 状态：pending / downloading / completed / failed / cancelled
                    progress INTEGER,                      -- 进度 0-100
                    total_bytes INTEGER,                   -- 文件总字节数
                    downloaded_bytes INTEGER,              -- 已下载字节数
                    speed_bytes_per_sec INTEGER,           -- 实时速度，字节/秒
                    error TEXT,                            -- 失败原因（中文）
                    created_at_millis INTEGER,             -- 创建时间，epoch 毫秒（排序用）
                    created_at TEXT,                       -- 创建时间（展示用字符串）
                    create_time TEXT,                      -- 创建时间（ISO-8601，审计字段）
                    update_time TEXT,                      -- 最后更新时间（ISO-8601，审计字段）
                    deleted BIT NOT NULL DEFAULT 0         -- 逻辑删除：0 未删除，1 已删除
                )
                """);
        jdbcTemplate.execute("""
                -- 创意工坊稍后再看表：只存加入时的物品快照，不触发下载、不随文件变化
                CREATE TABLE IF NOT EXISTS watch_later (
                    published_file_id TEXT PRIMARY KEY,  -- 工坊物品 ID（纯数字字符串）
                    title TEXT,                          -- 物品标题（加入时快照）
                    preview_url TEXT,                    -- 缩略图 URL（加入时快照）
                    creator TEXT,                        -- 作者名（加入时快照）
                    file_type INTEGER,                   -- 物品类型：0 社区物品，2 收藏集
                    views INTEGER,                       -- 浏览次数（加入时快照）
                    subscriptions INTEGER,               -- 订阅数（加入时快照）
                    favorited INTEGER,                   -- 收藏数（加入时快照）
                    added_at TEXT,                       -- 加入时间（ISO-8601，列表倒序依据）
                    create_time TEXT,                    -- 创建时间（ISO-8601）
                    update_time TEXT,                    -- 最后更新时间（ISO-8601）
                    deleted BIT NOT NULL DEFAULT 0        -- 逻辑删除：0 未删除，1 已删除
                )
                """);
        jdbcTemplate.execute("""
                -- 智能体配置表：前端自定义配置的持久化真源，一行对应一个智能体
                CREATE TABLE IF NOT EXISTS ai_agent_config (
                    agent_id TEXT PRIMARY KEY,           -- 智能体 ID（创建后不可修改）
                    agent_name TEXT,                     -- 智能体展示名称
                    agent_desc TEXT,                     -- 智能体描述
                    enabled BIT NOT NULL DEFAULT 1,      -- 是否启用：1 启用并装配，0 禁用
                    base_url TEXT,                       -- 模型接口 Base URL（OpenAI 兼容）
                    api_key TEXT,                        -- 模型接口密钥（单独存储，不写入 config_json）
                    completions_path TEXT,               -- 对话补全接口路径
                    embeddings_path TEXT,                -- 向量接口路径
                    model TEXT,                          -- 模型名称（引用模型配置库时为子表 model_name）
                    model_provider_id INTEGER,           -- 引用的模型配置主表 ID；NULL 表示手动填写模式
                    config_json TEXT,                    -- 非敏感完整配置 JSON（智能体、工具、工作流、运行器）
                    revision INTEGER NOT NULL DEFAULT 1, -- 配置版本号，每次成功保存 +1
                    name_overridden BIT NOT NULL DEFAULT 0,    -- YAML 同步时是否保留下用户在界面改过的展示名称
                    enabled_overridden BIT NOT NULL DEFAULT 0, -- YAML 同步时是否保留用户在界面切换过的启用状态
                    mcp_overridden BIT NOT NULL DEFAULT 0,     -- YAML 同步时是否保留用户自定义的 MCP 列表
                    skill_overridden BIT NOT NULL DEFAULT 0,   -- YAML 同步时是否保留用户自定义的技能列表
                    model_overridden BIT NOT NULL DEFAULT 0,   -- YAML 同步时是否保留用户自定义的模型接入配置
                    workflow_overridden BIT NOT NULL DEFAULT 0, -- YAML 同步时是否保留已编排的子智能体、工作流与入口
                    prompt_hidden BIT NOT NULL DEFAULT 0,      -- 提示词是否隐藏（继承自 YAML 提示词的自定义配置仍脱敏）
                    create_time TEXT,                    -- 创建时间（ISO-8601）
                    update_time TEXT,                    -- 最后更新时间（ISO-8601）
                    deleted BIT NOT NULL DEFAULT 0       -- 逻辑删除：0 未删除，1 已删除
                )
                """);
        jdbcTemplate.execute("""
                -- 模型配置主表：一行对应一组 URL + API Key + 接口路径，可被多个模型与智能体引用
                CREATE TABLE IF NOT EXISTS ai_model_provider (
                    id INTEGER PRIMARY KEY AUTOINCREMENT, -- 主表自增 ID
                    name TEXT NOT NULL,                   -- 配置名称（用户可见）
                    base_url TEXT NOT NULL,               -- 模型接口 Base URL（OpenAI 兼容）
                    api_key TEXT,                         -- 模型接口密钥；接口永不返回明文，仅返回 apiKeySet
                    completions_path TEXT NOT NULL DEFAULT 'v1/chat/completions', -- 对话补全路径
                    embeddings_path TEXT NOT NULL DEFAULT 'v1/embeddings',        -- 向量接口路径
                    create_time TEXT,                     -- 创建时间（ISO-8601）
                    update_time TEXT                      -- 最后更新时间（ISO-8601）
                )
                """);
        jdbcTemplate.execute("""
                -- 模型配置子表：一行对应主表下的一个模型 ID，与 ai_model_provider 一对多
                CREATE TABLE IF NOT EXISTS ai_model (
                    provider_id INTEGER NOT NULL,         -- 所属主表 ai_model_provider.id
                    model_name TEXT NOT NULL,             -- 模型 ID（同时作为请求里的 model 字段）
                    create_time TEXT,                     -- 创建时间（ISO-8601）
                    update_time TEXT,                     -- 最后更新时间（ISO-8601）
                    PRIMARY KEY (provider_id, model_name),
                    FOREIGN KEY (provider_id) REFERENCES ai_model_provider(id) ON DELETE CASCADE
                )
                """);
        jdbcTemplate.execute("""
                -- 智能体会话表：一行对应一个对话会话，state_json 保存 ADK Session.state 快照
                CREATE TABLE IF NOT EXISTS ai_chat_session (
                    session_id TEXT PRIMARY KEY,          -- 会话 ID（UUID，对应 ADK sessionId）
                    agent_id TEXT,                        -- 所属智能体 ID（业务层创建会话时写入；ADK 直接创建时可为空）
                    app_name TEXT NOT NULL,               -- ADK 应用名（装配时的 app-name）
                    user_id TEXT NOT NULL,                -- 用户标识（桌面端固定值）
                    title TEXT,                           -- 会话标题
                    state_json TEXT,                      -- ADK Session.state 的 JSON 快照（含工作流 outputKey）
                    version INTEGER NOT NULL DEFAULT 0,   -- 乐观锁版本号
                    event_count INTEGER NOT NULL DEFAULT 0, -- 已持久化事件数
                    last_message_at INTEGER,              -- 最后消息时间，epoch 毫秒（会话列表排序用）
                    create_time TEXT,                     -- 创建时间（ISO-8601）
                    update_time TEXT,                     -- 最后更新时间（ISO-8601）
                    deleted BIT NOT NULL DEFAULT 0        -- 逻辑删除：0 未删除，1 已删除
                )
                """);
        jdbcTemplate.execute("""
                CREATE INDEX IF NOT EXISTS idx_ai_chat_session_list
                    ON ai_chat_session(agent_id, user_id, last_message_at)
                """);
        jdbcTemplate.execute("""
                -- 智能体会话事件表：ADK Event 的追加日志（真相源），只增不改
                CREATE TABLE IF NOT EXISTS ai_chat_event (
                    seq INTEGER PRIMARY KEY AUTOINCREMENT, -- 自增序号，事件排序依据
                    event_id TEXT NOT NULL UNIQUE,        -- ADK 事件 ID（event.id）
                    session_id TEXT NOT NULL,             -- 所属会话 ID（关联 ai_chat_session.session_id）
                    invocation_id TEXT,                   -- 所属 runAsync 调用 ID（同一次运行的事件同值）
                    author TEXT,                          -- 事件作者：user / model / 子 Agent 名
                    event_type TEXT,                      -- 事件类型：user_message / model_message / tool_call / tool_result / compaction / other
                    content_text TEXT,                    -- 抽取出的可读文本（预览、搜索用）
                    event_json TEXT NOT NULL,             -- Event.toJson() 完整原始事件
                    timestamp_ms INTEGER,                 -- ADK 事件时间戳，epoch 毫秒
                    create_time TEXT                      -- 入库时间（ISO-8601）
                )
                """);
        jdbcTemplate.execute("""
                CREATE INDEX IF NOT EXISTS idx_ai_chat_event_session
                    ON ai_chat_event(session_id, seq)
                """);
        jdbcTemplate.execute("""
                -- 智能体会话轮次表：一个用户消息到最终回复为一轮，给 UI 当消息列表并保存回滚检查点
                CREATE TABLE IF NOT EXISTS ai_chat_turn (
                    id TEXT PRIMARY KEY,                  -- 轮次 ID（UUID）
                    session_id TEXT NOT NULL,             -- 所属会话 ID
                    user_seq INTEGER,                     -- 本轮用户消息事件的 seq（回滚截断起点）
                    last_seq INTEGER,                     -- 本轮最后一条事件的 seq（结束时回写）
                    user_text TEXT,                       -- 用户输入
                    assistant_text TEXT,                  -- 助手最终回答
                    thinking_text TEXT,                   -- 思考过程（可为空）
                    status TEXT,                          -- 状态：streaming / completed / failed / cancelled
                    error_message TEXT,                   -- 失败原因
                    state_before_json TEXT,               -- 本轮开始前的 Session.state 快照（回滚用）
                    prompt_tokens INTEGER,                -- 本轮累计输入 token
                    completion_tokens INTEGER,            -- 本轮累计输出 token
                    create_time TEXT,                     -- 创建时间（ISO-8601）
                    update_time TEXT,                     -- 最后更新时间（ISO-8601）
                    finish_time TEXT,                     -- 本轮结束时间（ISO-8601）
                    deleted BIT NOT NULL DEFAULT 0        -- 逻辑删除：0 未删除，1 已删除
                )
                """);
        jdbcTemplate.execute("""
                CREATE INDEX IF NOT EXISTS idx_ai_chat_turn_session
                    ON ai_chat_turn(session_id, user_seq)
                """);
        jdbcTemplate.execute("""
                -- 智能体工具文件备份表：写工具执行前保存目标文件快照，供轮次回滚时恢复本地文件
                CREATE TABLE IF NOT EXISTS ai_chat_tool_backup (
                    id TEXT PRIMARY KEY,                  -- 备份记录 ID（UUID）
                    session_id TEXT NOT NULL,             -- 所属会话 ID
                    turn_id TEXT NOT NULL,                -- 所属轮次 ID（关联 ai_chat_turn.id）
                    tool_name TEXT,                       -- 触发备份的工具名
                    tool_call_order INTEGER NOT NULL DEFAULT 0, -- 本轮内工具调用顺序（用于排查）
                    target_path TEXT NOT NULL,            -- 被修改文件的规范化绝对路径
                    backup_rel_path TEXT,                 -- 写前快照相对路径（相对 backups/agent 目录；原本不存在时为 NULL）
                    existed_before BIT NOT NULL DEFAULT 0,-- 写前目标是否存在：1 存在，0 原本不存在（回滚时需删除）
                    file_size INTEGER,                    -- 写前文件大小（字节）
                    before_sha256 TEXT,                   -- 写前内容 SHA-256
                    after_sha256 TEXT,                    -- 工具执行后内容 SHA-256（用于回滚冲突检测）
                    after_size INTEGER,                   -- 工具执行后文件大小（字节）
                    after_existed BIT,                    -- 工具执行后目标是否存在：1 存在，0 不存在（NULL 兼容旧数据，按 after_sha256 判断）
                    effect_kind TEXT DEFAULT 'file',      -- 记录类型：file 文件路径快照 / metadata 数据库元数据快照 / unsupported 不可逆操作标记
                    metadata_before_json TEXT,            -- effect_kind=metadata 时的执行前元数据快照（JSON）
                    metadata_after_json TEXT,             -- effect_kind=metadata 时的执行后补充信息（JSON，如新增回收站条目 ID）
                    status TEXT,                          -- 状态：pending / applied / partial / failed / restored / skipped_conflict / unsupported
                    error_message TEXT,                   -- 备份或工具执行错误信息
                    restore_time TEXT,                    -- 文件恢复时间（ISO-8601）
                    create_time TEXT,                     -- 创建时间（ISO-8601）
                    update_time TEXT,                     -- 最后更新时间（ISO-8601）
                    deleted BIT NOT NULL DEFAULT 0        -- 逻辑删除：0 未删除，1 已删除
                )
                """);
        jdbcTemplate.execute("""
                CREATE INDEX IF NOT EXISTS idx_ai_chat_tool_backup_session
                    ON ai_chat_tool_backup(session_id, turn_id)
                """);
        jdbcTemplate.execute("""
                CREATE INDEX IF NOT EXISTS idx_ai_chat_tool_backup_turn
                    ON ai_chat_tool_backup(turn_id)
                """);
        jdbcTemplate.execute("""
                CREATE UNIQUE INDEX IF NOT EXISTS uk_ai_chat_tool_backup_turn_path
                    ON ai_chat_tool_backup(turn_id, target_path)
                """);
        jdbcTemplate.execute("""
                -- schema 版本表：每完成一次结构变更插入一条
                CREATE TABLE IF NOT EXISTS schema_version (
                    version INTEGER PRIMARY KEY,           -- 版本号，从 1 递增
                    applied_at TEXT                        -- 应用时间（ISO-8601）
                )
                """);
    }

    /**
     * 为旧库补齐 create_time / update_time / deleted 列。
     *
     * <p>同时兜底恢复被早期版本误删的业务时间列，避免升级后查询报「no such column」。
     */
    private void ensureColumns() {
        for (String table : TABLES) {
            ensureColumn(table, "create_time", "TEXT");
            ensureColumn(table, "update_time", "TEXT");
            ensureColumn(table, "deleted", "BIT NOT NULL DEFAULT 0");
        }
        // v25：ai_chat_tool_backup 扩展为「文件路径快照 + 元数据快照 + 不可逆标记」统一效果日志
        ensureColumn("ai_chat_tool_backup", "after_existed", "BIT");
        ensureColumn("ai_chat_tool_backup", "effect_kind", "TEXT DEFAULT 'file'");
        ensureColumn("ai_chat_tool_backup", "metadata_before_json", "TEXT");
        ensureColumn("ai_chat_tool_backup", "metadata_after_json", "TEXT");
        // 后加的列：老库需要补列，否则 BaseMapper 查询会因缺列报错
        ensureColumn("mod_meta", "file_path", "TEXT");
        ensureColumn("mod_meta", "disabled", "BIT NOT NULL DEFAULT 0");
        ensureColumn("mod_tag", "hidden", "BIT NOT NULL DEFAULT 0");
        ensureColumn("mod_identity", "creation_time", "INTEGER");
        ensureColumn("download_task", "file_last_modified", "INTEGER");
        ensureColumn("ai_agent_config", "name_overridden", "BIT NOT NULL DEFAULT 0");
        ensureColumn("ai_agent_config", "enabled_overridden", "BIT NOT NULL DEFAULT 0");
        ensureColumn("ai_agent_config", "mcp_overridden", "BIT NOT NULL DEFAULT 0");
        ensureColumn("ai_agent_config", "skill_overridden", "BIT NOT NULL DEFAULT 0");
        ensureColumn("ai_agent_config", "model_overridden", "BIT NOT NULL DEFAULT 0");
        ensureColumn("ai_agent_config", "workflow_overridden", "BIT NOT NULL DEFAULT 0");
        ensureColumn("ai_agent_config", "prompt_hidden", "BIT NOT NULL DEFAULT 0");
        ensureColumn("ai_agent_config", "model_provider_id", "INTEGER");
    }

    /** 业务时间列：与审计列同形但语义不同，早期版本曾误当作旧审计列删除，这里保证存在 */
    private void restoreBusinessTimeColumns() {
        ensureColumn("problem_scan_session", "started_at", "TEXT");
        ensureColumn("problem_scan_session", "updated_at", "TEXT");
        // 旧版下载任务表已废弃，只在它仍然存在时补列，供一次性迁移读取；全新库没有这张表
        if (queryDdl("workshop_task") != null) {
            ensureColumn("workshop_task", "created_at", "TEXT");
        }
    }

    /**
     * 把历史上叫 created_at / updated_at 的审计列数据搬到 create_time / update_time，然后删除旧列。
     *
     * <p>只处理 {@link #LEGACY_TIME_TABLES}；最早的库只有 updated_at，没有 created_at，
     * 此时 create_time 用 update_time 回填。
     */
    private void migrateLegacyTimeColumns() {
        for (String table : LEGACY_TIME_TABLES) {
            if (hasColumn(table, "created_at")) {
                jdbcTemplate.update("""
                        UPDATE %s SET create_time = created_at WHERE create_time IS NULL AND created_at IS NOT NULL
                        """.formatted(table));
            }
            if (hasColumn(table, "updated_at")) {
                jdbcTemplate.update("""
                        UPDATE %s SET update_time = updated_at WHERE update_time IS NULL AND updated_at IS NOT NULL
                        """.formatted(table));
            }
            jdbcTemplate.update("""
                    UPDATE %s SET create_time = update_time WHERE create_time IS NULL AND update_time IS NOT NULL
                    """.formatted(table));
            dropColumnIfExists(table, "created_at");
            dropColumnIfExists(table, "updated_at");
        }
    }

    /**
     * 把旧库里 mod_tag.secondary_tags（JSON 数组字符串）拆到 mod_tag_secondary，然后删除旧列。
     *
     * <p>只为兼容已存在的库；新库没有这一列，可直接跳过。解析失败的行按空列表处理，不阻断启动。
     */
    private void migrateSecondaryTags() {
        if (!hasColumn("mod_tag", "secondary_tags")) {
            return;
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT file_name, secondary_tags FROM mod_tag WHERE secondary_tags IS NOT NULL");
        int migrated = 0;
        for (Map<String, Object> row : rows) {
            String fileName = String.valueOf(row.get("file_name"));
            String json = String.valueOf(row.get("secondary_tags"));
            List<String> tags = parseSecondaryTags(json);
            if (tags.isEmpty()) {
                continue;
            }
            String now = Instant.now().toString();
            for (int i = 0; i < tags.size(); i++) {
                String tag = tags.get(i);
                if (tag == null || tag.isBlank()) {
                    continue;
                }
                jdbcTemplate.update("""
                        INSERT INTO mod_tag_secondary(file_name, tag, sort_no, create_time, update_time, deleted)
                        VALUES (?, ?, ?, ?, ?, 0)
                        ON CONFLICT(file_name, tag) DO NOTHING
                        """, fileName, tag.trim(), i, now, now);
                migrated++;
            }
        }
        dropColumnIfExists("mod_tag", "secondary_tags");
        if (migrated > 0) {
            log.info("已把 {} 条二级标签拆到 mod_tag_secondary", migrated);
        }
    }

    private List<String> parseSecondaryTags(String json) {
        if (json == null || json.isBlank() || "[]".equals(json.trim())) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() {
            });
        } catch (Exception e) {
            log.warn("mod_tag.secondary_tags 解析失败，按空列表处理: {}", json, e);
            return List.of();
        }
    }

    /**
     * 重建 mod_identity：旧版把 identity_key 当唯一主键，大小/创建时间/修改时间完全相同的多个文件
     * （如分段音频包）会互相覆盖，导致行数缺失、下次扫描误判为「外部改名」。
     *
     * <p>新结构改用自增主键、不设唯一约束，同一身份键允许多行并存。
     * 只在缺少 id 列时重建，已迁移过的库不做任何事。
     */
    private void migrateModIdentityPrimaryKey() {
        if (queryDdl("mod_identity") == null) {
            return;
        }
        if (columnNames("mod_identity").stream().anyMatch("id"::equalsIgnoreCase)) {
            return;
        }
        jdbcTemplate.execute("DROP TABLE IF EXISTS mod_identity__legacy_pk");
        jdbcTemplate.execute("ALTER TABLE mod_identity RENAME TO mod_identity__legacy_pk");
        createTables();
        copyCommonColumns("mod_identity__legacy_pk", "mod_identity");
        jdbcTemplate.execute("DROP TABLE mod_identity__legacy_pk");
        log.info("SQLite 表 mod_identity 已重建为自增主键（允许身份键重复）");
    }

    /**
     * 把旧版 workshop_task 中的下载任务搬进通用的 download_task。
     *
     * <p>下载功能已抽成公共模块，旧表不再写入；这里一次性搬运并把原行软删，
     * 保留用户已有的下载历史。表不存在或已搬过（download_task 有同 id）时跳过。
     */
    private void migrateWorkshopDownloads() {
        if (queryDdl("workshop_task") == null) {
            return;
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT id, workshop_id, title, file_url, filename, declared_size, addon_dir, file_path,
                       status, progress, total_bytes, downloaded_bytes, speed_bytes_per_sec, error,
                       created_at_millis, created_at
                FROM workshop_task WHERE deleted = 0
                """);
        int migrated = 0;
        for (Map<String, Object> row : rows) {
            String id = String.valueOf(row.get("id"));
            if (Boolean.TRUE.equals(hasDownloadTask(id))) {
                continue;
            }
            jdbcTemplate.update("""
                    INSERT INTO download_task
                        (id, source, source_id, title, file_url, filename, save_dir, file_path, expected_size,
                         cleanup_pattern, status, progress, total_bytes, downloaded_bytes, speed_bytes_per_sec,
                         error, created_at_millis, created_at, create_time, update_time, deleted)
                    VALUES (?, 'workshop', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0)
                    """,
                    id, row.get("workshop_id"), row.get("title"), row.get("file_url"), row.get("filename"),
                    row.get("addon_dir"), row.get("file_path"), row.get("declared_size"),
                    "*.vpk", row.get("status"), row.get("progress"), row.get("total_bytes"),
                    row.get("downloaded_bytes"), row.get("speed_bytes_per_sec"), row.get("error"),
                    row.get("created_at_millis"), row.get("created_at"),
                    Instant.now().toString(), Instant.now().toString());
            migrated++;
        }
        if (migrated > 0) {
            log.info("已把 {} 条工坊下载任务迁移到 download_task", migrated);
        }
    }

    /** download_task 中是否已存在该 ID（含已软删的行，避免唯一主键冲突） */
    private Boolean hasDownloadTask(String id) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM download_task WHERE id = ?", Integer.class, id);
        return count != null && count > 0;
    }

    // ==================== DDL 注释维护 ====================

    /**
     * 让已存在的表带上建表注释。
     *
     * <p>SQLite 没有列注释元数据，注释只存在 sqlite_master.sql 里，而 CREATE TABLE IF NOT EXISTS
     * 不会更新已存在表的 DDL。因此对「已存在且 DDL 里没有注释」的表执行
     * 「改名 → 建新表 → 回填数据 → 删旧表」，保证工具里能看到字段说明。
     *
     * <p>只在所有数据迁移之后执行，避免边迁移边重建；没有需要重建的表时不做任何事。
     */
    private void refreshTableComments() {
        List<String> needsRebuild = new ArrayList<>();
        for (String table : ALL_TABLES) {
            String ddl = queryDdl(table);
            if (ddl != null && (!ddl.contains("--") || missingCommentColumn(table, ddl))) {
                needsRebuild.add(table);
            }
        }
        if (needsRebuild.isEmpty()) {
            return;
        }

        // 索引名全局唯一，先删掉旧索引，等新表建完由 createTables 重新创建
        jdbcTemplate.execute("DROP INDEX IF EXISTS idx_mod_tag_secondary_tag");
        jdbcTemplate.execute("DROP INDEX IF EXISTS idx_problem_scan_item_session");
        jdbcTemplate.execute("DROP INDEX IF EXISTS idx_recycle_item_deleted_at");
        jdbcTemplate.execute("DROP INDEX IF EXISTS idx_ai_chat_session_list");
        jdbcTemplate.execute("DROP INDEX IF EXISTS idx_ai_chat_event_session");
        jdbcTemplate.execute("DROP INDEX IF EXISTS idx_ai_chat_turn_session");
        jdbcTemplate.execute("DROP INDEX IF EXISTS idx_ai_chat_tool_backup_session");
        jdbcTemplate.execute("DROP INDEX IF EXISTS idx_ai_chat_tool_backup_turn");
        jdbcTemplate.execute("DROP INDEX IF EXISTS uk_ai_chat_tool_backup_turn_path");

        List<String> legacyNames = new ArrayList<>();
        for (String table : needsRebuild) {
            String legacy = table + "__legacy_comment";
            jdbcTemplate.execute("ALTER TABLE " + table + " RENAME TO " + legacy);
            legacyNames.add(legacy);
        }

        createTables();

        for (int i = 0; i < needsRebuild.size(); i++) {
            String table = needsRebuild.get(i);
            String legacy = legacyNames.get(i);
            copyCommonColumns(legacy, table);
            jdbcTemplate.execute("DROP TABLE " + legacy);
            log.info("SQLite 表 {} 已重建以补全字段注释", table);
        }
    }

    /**
     * 记录「后加且必须带注释」的列：表名 → 列名列表。
     *
     * <p>ALTER TABLE ADD COLUMN 补出来的列在 sqlite_master 里没有注释，
     * 只检查「DDL 里是否含 --」会漏掉这种情况，需要按列补一次重建。
     */
    private static final Map<String, List<String>> COMMENTED_ADDED_COLUMNS = Map.of(
            "mod_meta", List.of("file_path", "disabled"),
            "mod_tag", List.of("hidden"),
            "download_task", List.of("file_last_modified"),
            "ai_agent_config", List.of("workflow_overridden"));

    /**
     * 判断后加列是否缺少注释。
     *
     * @param table 表名
     * @param ddl   当前建表语句
     * @return 有后加列缺少注释时返回 true
     */
    private boolean missingCommentColumn(String table, String ddl) {
        List<String> columns = COMMENTED_ADDED_COLUMNS.get(table);
        if (columns == null) {
            return false;
        }
        List<String> lines = new ArrayList<>();
        for (String line : ddl.split("\n")) {
            lines.add(line.trim().toLowerCase(java.util.Locale.ROOT));
        }
        for (String column : columns) {
            for (String trimmed : lines) {
                if (!trimmed.startsWith(column + " ")) {
                    continue;
                }
                if (!trimmed.contains("--")) {
                    return true;
                }
                break;
            }
        }
        return false;
    }

    /** 读取表在 sqlite_master 中的建表语句；表不存在返回 null */
    private String queryDdl(String table) {
        List<String> ddl = jdbcTemplate.queryForList(
                "SELECT sql FROM sqlite_master WHERE type='table' AND name = ?", String.class, table);
        return ddl.isEmpty() ? null : ddl.get(0);
    }

    /** 按「旧表与新表的公共列」回填数据，避免列增减导致 INSERT 失败 */
    private void copyCommonColumns(String fromTable, String toTable) {
        List<String> fromColumns = columnNames(fromTable);
        List<String> toColumns = columnNames(toTable);
        List<String> common = new ArrayList<>();
        for (String column : fromColumns) {
            for (String target : toColumns) {
                if (target.equalsIgnoreCase(column)) {
                    common.add(target);
                    break;
                }
            }
        }
        if (common.isEmpty()) {
            log.warn("表 {} 与 {} 没有公共列，跳过数据回填", fromTable, toTable);
            return;
        }
        String columnList = String.join(", ", common);
        jdbcTemplate.update("INSERT INTO " + toTable + " (" + columnList + ") SELECT " + columnList + " FROM " + fromTable);
    }

    private List<String> columnNames(String table) {
        List<String> names = new ArrayList<>();
        for (Map<String, Object> item : jdbcTemplate.queryForList("PRAGMA table_info(" + table + ")")) {
            names.add(String.valueOf(item.get("name")));
        }
        return names;
    }

    private void ensureColumn(String table, String column, String definition) {
        if (!hasColumn(table, column)) {
            jdbcTemplate.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
            log.info("SQLite 表 {} 新增列 {}", table, column);
        }
    }

    private void dropColumnIfExists(String table, String column) {
        if (hasColumn(table, column)) {
            jdbcTemplate.execute("ALTER TABLE " + table + " DROP COLUMN " + column);
            log.info("SQLite 表 {} 删除旧列 {}", table, column);
        }
    }

    private boolean hasColumn(String table, String column) {
        return jdbcTemplate.queryForList("PRAGMA table_info(" + table + ")").stream()
                .anyMatch(item -> column.equalsIgnoreCase(String.valueOf(item.get("name"))));
    }

    private void insertSchemaVersion() {
        for (int version = 1; version <= SCHEMA_VERSION; version++) {
            jdbcTemplate.update("INSERT OR IGNORE INTO schema_version(version, applied_at) VALUES (?, ?)",
                    version, Instant.now().toString());
        }
    }
}
