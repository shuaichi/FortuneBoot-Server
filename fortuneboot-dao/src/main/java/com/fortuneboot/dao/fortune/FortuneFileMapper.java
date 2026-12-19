package com.fortuneboot.dao.fortune;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fortuneboot.domain.entity.fortune.FortuneFileEntity;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 账单文件
 *
 * @Author work.chi.zhang@gmail.com
 * @Date 2024/6/5 23:02
 **/
public interface FortuneFileMapper extends BaseMapper<FortuneFileEntity> {

    /**
     * 根据id物理删除
     *
     * @param ids
     */
    void phyDeleteByIds(@Param("ids") List<Long> ids);

    /**
     * 根据账单id物理删除（避免加载 file_data BLOB）
     *
     * @param billId 账单id
     */
    void phyDeleteByBillId(Long billId);

    /**
     * 根据归物id物理删除附件（避免加载 file_data BLOB）
     *
     * @param goodsKeeperId 归物id
     */
    void phyDeleteByGoodsKeeperId(Long goodsKeeperId);
}
