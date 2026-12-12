package net.kick.bis.trigger.http.support;

/*
 * 文件职责：统一解析并校验配置中的 addons 目录，供各 Controller 复用。
 * 所属层：trigger / 接口层支撑组件。
 * 数据流：IConfigStore.get().getAddonDir() → 判空 → 判目录存在 → 返回 Path；失败抛 AppException 由全局处理器转换。
 */

import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.types.enums.ResponseCode;
import net.kick.bis.types.exception.AppException;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * addons 目录解析组件：取配置 + 判空 + 判目录三元校验的唯一入口。
 *
 * <p>未配置目录抛 0006（前端可据此引导去设置页），目录不存在或不是文件夹抛 0002。
 */
@Component
public class AddonDirResolver {

    @Autowired
    private IConfigStore configStore;

    /**
     * 读取并校验 addons 目录。
     *
     * @return 存在且为目录的 addons 路径
     * @throws AppException 未配置目录（0006）或目录不存在/不是目录（0002）
     */
    public Path require() {
        String dir = configStore.get().getAddonDir();
        if (StringUtils.isBlank(dir)) {
            throw new AppException(ResponseCode.ADDON_DIR_NOT_CONFIGURED.getCode(),
                    "请先在设置中选择 Left 4 Dead 2 游戏目录");
        }
        Path path = Paths.get(dir);
        if (!Files.isDirectory(path)) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER.getCode(),
                    "游戏目录下的 left4dead2/addons 不存在：" + dir);
        }
        return path;
    }
}
