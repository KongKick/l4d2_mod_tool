package net.kick.bis.trigger.http.converter;

import net.kick.bis.api.dto.RecentServerDTO;
import net.kick.bis.api.dto.SavedServerDTO;
import net.kick.bis.api.dto.ServerImportResultDTO;
import net.kick.bis.api.dto.ServerStatusDTO;
import net.kick.bis.api.dto.ServerStorageDTO;
import net.kick.bis.domain.server.model.valobj.RecentServer;
import net.kick.bis.domain.server.model.valobj.SavedServer;
import net.kick.bis.domain.server.model.valobj.ServerImportResult;
import net.kick.bis.domain.server.model.valobj.ServerStatus;
import net.kick.bis.domain.server.model.valobj.ServerStorage;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 服务器收藏 / 最近连接 / 在线状态 领域模型 ↔ API DTO 的映射。
 *
 * <p>顶层标量字段用 BeanUtils 拷贝，嵌套列表逐项映射；请求 DTO 也在这里转回领域模型。
 */
@Component
public class ServerDtoConverter {

    /** 服务器仓库：servers / recent 逐项映射 */
    public ServerStorageDTO toStorageDTO(ServerStorage storage) {
        if (storage == null) {
            return null;
        }
        ServerStorageDTO storageDTO = new ServerStorageDTO();
        BeanUtils.copyProperties(storage, storageDTO, "servers", "recent");
        storageDTO.setServers(toSavedServerDTOList(storage.getServers()));
        storageDTO.setRecent(toRecentServerDTOList(storage.getRecent()));
        return storageDTO;
    }

    /** 收藏条目；null 入参返回 null */
    public SavedServerDTO toSavedServerDTO(SavedServer server) {
        if (server == null) {
            return null;
        }
        SavedServerDTO serverDTO = new SavedServerDTO();
        BeanUtils.copyProperties(server, serverDTO);
        return serverDTO;
    }

    /** 收藏列表；null 入参返回空列表 */
    public List<SavedServerDTO> toSavedServerDTOList(List<SavedServer> servers) {
        List<SavedServerDTO> result = new ArrayList<>();
        if (servers == null) {
            return result;
        }
        for (SavedServer server : servers) {
            result.add(toSavedServerDTO(server));
        }
        return result;
    }

    /** 最近连接条目；null 入参返回 null */
    public RecentServerDTO toRecentServerDTO(RecentServer server) {
        if (server == null) {
            return null;
        }
        RecentServerDTO serverDTO = new RecentServerDTO();
        BeanUtils.copyProperties(server, serverDTO);
        return serverDTO;
    }

    /** 最近连接列表；null 入参返回空列表 */
    public List<RecentServerDTO> toRecentServerDTOList(List<RecentServer> servers) {
        List<RecentServerDTO> result = new ArrayList<>();
        if (servers == null) {
            return result;
        }
        for (RecentServer server : servers) {
            result.add(toRecentServerDTO(server));
        }
        return result;
    }

    /** 在线状态；null 入参返回 null */
    public ServerStatusDTO toServerStatusDTO(ServerStatus status) {
        if (status == null) {
            return null;
        }
        ServerStatusDTO statusDTO = new ServerStatusDTO();
        BeanUtils.copyProperties(status, statusDTO);
        return statusDTO;
    }

    /** 保存请求 DTO → 领域模型；null 入参返回 null */
    public SavedServer toSavedServer(SavedServerDTO requestDTO) {
        if (requestDTO == null) {
            return null;
        }
        SavedServer server = new SavedServer();
        BeanUtils.copyProperties(requestDTO, server);
        return server;
    }

    /** 导入统计；null 入参返回 null */
    public ServerImportResultDTO toImportResultDTO(ServerImportResult result) {
        if (result == null) {
            return null;
        }
        ServerImportResultDTO resultDTO = new ServerImportResultDTO();
        BeanUtils.copyProperties(result, resultDTO, "messages");
        resultDTO.setMessages(result.getMessages() == null ? new ArrayList<>() : result.getMessages());
        return resultDTO;
    }
}
