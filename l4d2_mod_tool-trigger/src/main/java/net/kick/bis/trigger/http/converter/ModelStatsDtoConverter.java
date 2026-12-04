package net.kick.bis.trigger.http.converter;

import net.kick.bis.api.dto.ModModelStatsDTO;
import net.kick.bis.api.dto.ModelStatDTO;
import net.kick.bis.api.dto.ModelStatsResultDTO;
import net.kick.bis.domain.mod.model.valobj.ModModelStats;
import net.kick.bis.domain.mod.model.valobj.ModelStat;
import net.kick.bis.domain.mod.model.valobj.ModelStatsResult;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 模型面数统计领域模型 → API DTO 的映射。
 *
 * <p>items / models 需要逐项映射；location 在 domain 是枚举、DTO 是字符串，
 * 统一在这里取 value。
 */
@Component
public class ModelStatsDtoConverter {

    /** 统计汇总；items 为空或 null 时返回空列表 */
    public ModelStatsResultDTO toDTO(ModelStatsResult result) {
        if (result == null) {
            return null;
        }
        ModelStatsResultDTO resultDTO = new ModelStatsResultDTO();
        BeanUtils.copyProperties(result, resultDTO, "items");

        List<ModModelStatsDTO> itemDTOS = new ArrayList<>();
        if (result.getItems() != null) {
            for (ModModelStats item : result.getItems()) {
                itemDTOS.add(toModModelStatsDTO(item));
            }
        }
        resultDTO.setItems(itemDTOS);
        return resultDTO;
    }

    /** 单个 Mod 明细：models 逐项映射，location 取枚举 value */
    private ModModelStatsDTO toModModelStatsDTO(ModModelStats item) {
        if (item == null) {
            return null;
        }
        ModModelStatsDTO itemDTO = new ModModelStatsDTO();
        BeanUtils.copyProperties(item, itemDTO, "models", "location");
        itemDTO.setLocation(item.getLocation() == null ? null : item.getLocation().getValue());

        List<ModelStatDTO> modelDTOS = new ArrayList<>();
        if (item.getModels() != null) {
            for (ModelStat model : item.getModels()) {
                modelDTOS.add(toModelStatDTO(model));
            }
        }
        itemDTO.setModels(modelDTOS);
        return itemDTO;
    }

    /** 单个模型面数；字段与 DTO 一一对应 */
    private ModelStatDTO toModelStatDTO(ModelStat model) {
        if (model == null) {
            return null;
        }
        ModelStatDTO modelDTO = new ModelStatDTO();
        BeanUtils.copyProperties(model, modelDTO);
        return modelDTO;
    }
}
