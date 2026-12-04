package net.kick.bis.domain.server.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 服务器仓库：收藏列表 + 最近连接。
 *
 * <p>领域层的读取结果模型，由 IServerRegistryService.get() 组装返回，不再直接对应磁盘文件。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ServerStorage {

    /** 收藏的服务器列表，按 weight 降序排列；无收藏时为空列表（默认初始化，不返回 null） */
    @Builder.Default
    private List<SavedServer> servers = new ArrayList<>();

    /** 最近连接列表，最新的在最前，同一地址只保留一条；无记录时为空列表 */
    @Builder.Default
    private List<RecentServer> recent = new ArrayList<>();
}
