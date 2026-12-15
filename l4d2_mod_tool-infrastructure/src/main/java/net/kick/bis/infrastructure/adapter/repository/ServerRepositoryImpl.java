package net.kick.bis.infrastructure.adapter.repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import net.kick.bis.domain.server.model.valobj.RecentServer;
import net.kick.bis.domain.server.model.valobj.SavedServer;
import net.kick.bis.domain.server.adapter.repository.IServerRepository;
import net.kick.bis.infrastructure.dao.mapper.RecentServerMapper;
import net.kick.bis.infrastructure.dao.mapper.ServerMapper;
import net.kick.bis.infrastructure.dao.po.RecentServerPO;
import net.kick.bis.infrastructure.dao.po.ServerPO;
import net.kick.bis.types.enums.ServerSortEnum;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 服务器仓储的 SQLite 实现。
 *
 * <p>两条查询都按显式列名排序：收藏按 weight 降序，最近连接按 last_connected_at 降序；
 * 写入走 ON CONFLICT UPSERT，逻辑删除后的记录再次保存会恢复原行；
 * PO 与领域对象之间的转换集中在本类，不扩散到 domain。
 */
@Component
public class ServerRepositoryImpl implements IServerRepository {

    private static final String COLUMN_WEIGHT = "weight";
    private static final String COLUMN_NAME = "name";
    private static final String COLUMN_CREATE_TIME = "create_time";
    private static final String COLUMN_UPDATE_TIME = "update_time";
    private static final String COLUMN_LAST_CONNECTED_AT = "last_connected_at";

    @Autowired
    private ServerMapper serverMapper;

    @Autowired
    private RecentServerMapper recentServerMapper;

    @Override
    public List<SavedServer> findServers() {
        List<ServerPO> rows = serverMapper.selectList(
                new QueryWrapper<ServerPO>().orderByDesc(COLUMN_WEIGHT));
        List<SavedServer> result = new ArrayList<>(rows.size());
        for (ServerPO po : rows) {
            result.add(toSavedServer(po));
        }
        return result;
    }

    /**
     * 按指定字段与方向查询收藏。
     *
     * <p>用显式列名排序便于 native 适配；名称不区分大小写由 SQLite 默认的比较行为兜底，
     * 时间列是 ISO-8601 文本，字典序与时间先后一致。
     */
    @Override
    public List<SavedServer> findServers(ServerSortEnum sort, boolean ascending) {
        if (sort == null) {
            return findServers();
        }
        String column = switch (sort) {
            case NAME -> COLUMN_NAME;
            case UPDATED_AT -> COLUMN_UPDATE_TIME;
            default -> COLUMN_CREATE_TIME;
        };
        QueryWrapper<ServerPO> wrapper = new QueryWrapper<>();
        // 空值排最后：先按「是否为空」分组，再按目标列排序，正序倒序都不会让 NULL 顶到最前
        wrapper.orderByAsc("CASE WHEN " + column + " IS NULL THEN 1 ELSE 0 END");
        if (ascending) {
            wrapper.orderByAsc(column);
        } else {
            wrapper.orderByDesc(column);
        }
        List<ServerPO> rows = serverMapper.selectList(wrapper);
        List<SavedServer> result = new ArrayList<>(rows.size());
        for (ServerPO po : rows) {
            result.add(toSavedServer(po));
        }
        return result;
    }

    @Override
    public SavedServer findServer(String id) {
        ServerPO po = serverMapper.selectById(id);
        return po == null ? null : toSavedServer(po);
    }

    @Override
    public void upsertServer(SavedServer server) {
        LocalDateTime now = LocalDateTime.now();
        serverMapper.upsert(ServerPO.builder()
                .id(server.getId())
                .name(server.getName() == null ? "" : server.getName())
                .address(server.getAddress())
                .weight(server.getWeight() == null ? 0 : server.getWeight())
                .createTime(now)
                .updateTime(now)
                .build());
    }

    @Override
    public void deleteServer(String id) {
        // 不用 deleteById：MP 的 deleteById(Serializable) 是接口 default 方法，native 下代理无法分发
        serverMapper.delete(new QueryWrapper<ServerPO>().eq("id", id));
    }

    @Override
    public List<RecentServer> findRecent(int limit) {
        List<RecentServer> result = new ArrayList<>();
        if (limit <= 0) {
            return result;
        }
        List<RecentServerPO> rows = recentServerMapper.selectList(
                new QueryWrapper<RecentServerPO>().orderByDesc(COLUMN_LAST_CONNECTED_AT));
        for (RecentServerPO po : rows) {
            if (result.size() >= limit) {
                break;
            }
            result.add(RecentServer.builder()
                    .name(po.getName() == null ? "" : po.getName())
                    .address(po.getAddress())
                    .lastConnectedAt(po.getLastConnectedAt())
                    .build());
        }
        return result;
    }

    @Override
    public void upsertRecent(RecentServer recent) {
        LocalDateTime now = LocalDateTime.now();
        // 地址主键为 COLLATE NOCASE，ON CONFLICT 即按大小写不敏感匹配
        recentServerMapper.upsert(RecentServerPO.builder()
                .address(recent.getAddress())
                .name(recent.getName() == null ? "" : recent.getName())
                .lastConnectedAt(recent.getLastConnectedAt())
                .createTime(now)
                .updateTime(now)
                .build());
    }

    @Override
    public void deleteRecent(String address) {
        recentServerMapper.delete(new QueryWrapper<RecentServerPO>().eq("address", address));
    }

    @Override
    public boolean isEmpty() {
        return serverMapper.selectCount(null) == 0 && recentServerMapper.selectCount(null) == 0;
    }

    private SavedServer toSavedServer(ServerPO po) {
        return SavedServer.builder()
                .id(po.getId())
                .name(po.getName() == null ? "" : po.getName())
                .address(po.getAddress())
                .weight(po.getWeight() == null ? 0 : po.getWeight())
                .createdAt(po.getCreateTime() == null ? null : po.getCreateTime().toString())
                .updatedAt(po.getUpdateTime() == null ? null : po.getUpdateTime().toString())
                .build();
    }
}
