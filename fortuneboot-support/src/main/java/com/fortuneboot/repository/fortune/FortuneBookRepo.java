package com.fortuneboot.repository.fortune;

import com.baomidou.mybatisplus.extension.service.IService;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;

import java.util.List;

/**
 * 账本
 *
 * @Author work.chi.zhang@gmail.com
 * @Date 2024/6/4 23:13
 **/
public interface FortuneBookRepo extends IService<FortuneBookEntity> {

    /**
     * 根据分组id查询
     *
     * @return
     */
    List<FortuneBookEntity> getByGroupId(Long groupId);

    /**
     * 查询启用的账本
     *
     * @param groupId
     * @return
     */
    List<FortuneBookEntity> getEnableBookList(Long groupId);

    /**
     * 同事务原子自增账本流水单调修订水位号（M0-S4）
     */
    int incrementBillRevision(Long bookId);

    /**
     * 读取账本当前流水单调修订水位号（M0-S4）
     */
    long getBillRevision(Long bookId);
}
