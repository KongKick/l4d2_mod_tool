/**
 * 数据传输对象 xxxRequestDTO xxxResponseDTO
 *
 * 层次：API 契约层（l4d2_mod_tool-api）—— DTO。
 * 命名约定：xxxRequestDTO 为请求体（@RequestBody 入参）；xxxResultDTO / xxxResponseDTO 为响应数据（通常包在 Response&lt;T&gt; 中）；
 *         其余无后缀的 DTO（如 WorkshopItemDTO、SnapshotSummaryDTO）既作响应元素，也作嵌套结构复用。
 * 业务分组与所属接口：
 * - 智能体：CreateSessionRequestDTO / CreateSessionResponseDTO / ChatRequestDTO / ChatResponseDTO / AiAgentConfigResponseDTO → /api/v1（AgentServiceController）
 * - Mod 管理：ModInfoResponseDTO / ModDetailResponseDTO / ModChapterDTO / ToggleModRequestDTO / BatchOpsRequestDTO / BatchOpResultDTO / ImportModsRequestDTO / ModImportResultDTO / SetTagsRequestDTO / SetModHiddenRequestDTO / RenameModRequestDTO / ExportZipRequestDTO / ExportZipResultDTO / MoveModsRequestDTO / MoveModsResultDTO / ModLoadOrderResponseDTO / SaveModLoadOrderRequestDTO → /api/v1/mods
 * - 工具配置：ToolConfigResponseDTO / SaveAddonDirRequestDTO / SaveWorkshopDataSourceRequestDTO / SaveWorkshopDnsRequestDTO / SaveWorkshopDataRequestDTO → /api/v1/toolConfig
 * - VPK 工具箱：VpkPackRequestDTO / VpkPackResultDTO / VpkUnpackRequestDTO / VpkUnpackResultDTO → /api/v1/tools/vpk
 * - 喷漆：SprayMakeRequestDTO / SprayPreviewRequestDTO / SprayPreviewDTO / SprayExportResultDTO / SprayInstallResultDTO → /api/v1/tools/spray
 * - 模型面数：ModelStatsResultDTO / ModModelStatsDTO / ModelStatDTO → /api/v1/tools/model-stats
 * - 崩溃转储：MinidumpParseRequestDTO / MinidumpResultDTO → /api/v1/tools/minidump
 * - 问题 Mod 排查：ProblemScanSessionDTO / ProblemScanItemDTO / ProblemScanSubmitRequestDTO → /api/v1/tools/problem-scan
 * - 冲突检测：ConflictResultDTO / ConflictGroupDTO / ConflictVpkDTO → /api/v1/conflicts
 * - 工坊：Workshop* → /api/v1/workshop
 * - 服务器：SavedServerDTO / RecentServerDTO / ServerStorageDTO / ServerStatusDTO / JoinServerRequestDTO → /api/v1/servers
 * - 快照：Snapshot* / CreateSnapshotRequestDTO → /api/v1/snapshots
 */
package net.kick.bis.api.dto;
