package net.kick.bis.infrastructure.adapter.repository;

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.mod.adapter.repository.IModIdentityRepository;
import net.kick.bis.domain.mod.model.valobj.ModIdentity;
import net.kick.bis.infrastructure.dao.mapper.ModIdentityMapper;
import net.kick.bis.infrastructure.dao.po.ModIdentityPO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Mod 文件身份仓储的 SQLite 实现。
 *
 * <p>只保存文件系统身份与当前文件名的映射；解析结果与标签分别在 mod_meta / mod_tag。
 * 记录以绝对路径区分：同一身份键允许重复（分段包可能大小/时间完全一致），
 * 同名的根目录与 workshop 文件也能同时存在。
 */
@Slf4j
@Component
public class ModIdentityRepositoryImpl implements IModIdentityRepository {

    @Autowired
    private ModIdentityMapper modIdentityMapper;

    @Override
    public List<ModIdentity> findAll() {
        List<ModIdentityPO> rows = modIdentityMapper.selectAll();
        List<ModIdentity> result = new ArrayList<>(rows.size());
        for (ModIdentityPO po : rows) {
            result.add(new ModIdentity(
                    po.getFileKey(),
                    po.getFileName(),
                    po.getFilePath(),
                    po.getSizeBytes() == null ? 0L : po.getSizeBytes(),
                    po.getLastModified() == null ? 0L : po.getLastModified(),
                    po.getCreationTime() == null ? 0L : po.getCreationTime()));
        }
        return result;
    }

    @Override
    public void upsert(ModIdentity identity) {
        LocalDateTime now = LocalDateTime.now();
        // 同一路径只保留最新一条快照：身份键可能重复，不能靠 identity_key 判重
        modIdentityMapper.deleteByFilePath(identity.getFilePath());
        modIdentityMapper.insert(ModIdentityPO.builder()
                .identityKey(identity.getIdentityKey())
                .fileKey(identity.getFileKey())
                .fileName(identity.getFileName())
                .filePath(identity.getFilePath())
                .sizeBytes(identity.getSizeBytes())
                .lastModified(identity.getLastModified())
                .creationTime(identity.getCreationTime())
                .createTime(now)
                .updateTime(now)
                .build());
    }

    @Override
    public void deleteExcept(Collection<String> keepFilePaths) {
        if (keepFilePaths == null || keepFilePaths.isEmpty()) {
            // 全量为空时不清理：可能是 addons 目录暂时不可读，避免误删全部身份记录
            return;
        }
        modIdentityMapper.deleteNotIn(new ArrayList<>(keepFilePaths));
    }

    @Override
    public void deleteByFilePath(String filePath) {
        if (filePath == null || filePath.isBlank()) {
            return;
        }
        modIdentityMapper.deleteByFilePath(filePath);
    }
}
