package com.fortuneboot.factory.fortune.model;

import cn.hutool.core.bean.BeanUtil;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.*;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;
import com.fortuneboot.domain.entity.fortune.FortuneGroupEntity;
import com.fortuneboot.repository.fortune.FortuneBookRepo;
import com.fortuneboot.repository.fortune.FortuneGroupRepo;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.*;

/**
 * @author zhangchi118
 * @date 2024/11/29 16:10
 **/
@Data
@EqualsAndHashCode(callSuper = true)
public class FortuneBookModel extends FortuneBookEntity {

    private final FortuneBookRepo fortuneBookRepo;
    private FortuneGroupRepo fortuneGroupRepo;

    public FortuneBookModel(FortuneBookRepo repository) {
        this.fortuneBookRepo = repository;
    }

    public FortuneBookModel(FortuneBookRepo repository, FortuneGroupRepo groupRepo) {
        this.fortuneBookRepo = repository;
        this.fortuneGroupRepo = groupRepo;
    }

    public FortuneBookModel(FortuneBookEntity entity, FortuneBookRepo repository) {
        this(entity, repository, null);
    }

    public FortuneBookModel(FortuneBookEntity entity, FortuneBookRepo repository, FortuneGroupRepo groupRepo) {
        if (Objects.nonNull(entity)) {
            BeanUtil.copyProperties(entity, this);
        }
        this.fortuneBookRepo = repository;
        this.fortuneGroupRepo = groupRepo;
    }

    public void loadAddCommand(FortuneBookAddCommand command) {
        if (Objects.nonNull(command)) {
            BeanUtil.copyProperties(command, this, "bookId");
        }
    }

    public void loadModifyCommand(FortuneBookModifyCommand command) {
        if (Objects.isNull(command)) {
            return;
        }
        // 隔离 groupId / enable / recycleBin，防止 ACTOR 通过 book/modify 越权启停账本或绕过默认账本停用校验
        BeanUtil.copyProperties(command, this, "bookId", "groupId", "enable", "recycleBin");
    }

    public void checkDisableDefault(FortuneGroupModel fortuneGroupModel) {
        if (Objects.equals(fortuneGroupModel.getDefaultBookId(), this.getBookId())) {
            throw new ApiException(ErrorCode.Business.BOOK_CANNOT_DISABLE_DEFAULT_BOOK);
        }
    }

    public void checkRemoveDefault(FortuneGroupModel fortuneGroupModel) {
        if (Objects.equals(fortuneGroupModel.getDefaultBookId(), this.getBookId())) {
            throw new ApiException(ErrorCode.Business.BOOK_DEFAULT_CAN_NOT_REMOVE);
        }
    }

    public void checkNotInRecycleBin() {
        if (Boolean.TRUE.equals(this.getRecycleBin())) {
            throw new ApiException(ErrorCode.Business.BOOK_PLEASE_MOVE_OUT_RECYCLE_BIN_FIRST);
        }
    }

    public void checkUsable() {
        this.checkNotInRecycleBin();
        if (Boolean.FALSE.equals(this.getEnable())) {
            throw new ApiException(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION,
                    "账本已停用，无法执行该操作：" + this.getBookName());
        }
        if (Objects.nonNull(this.fortuneGroupRepo) && Objects.nonNull(this.getGroupId())) {
            FortuneGroupEntity group = this.fortuneGroupRepo.getById(this.getGroupId());
            if (Objects.nonNull(group) && Boolean.FALSE.equals(group.getEnable())) {
                throw new ApiException(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION,
                        "分组已停用，无法执行该操作：" + group.getGroupName());
            }
        }
    }

    public void checkGroupId(Long groupId) {
        if (!this.getGroupId().equals(groupId)) {
            throw new ApiException(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION);
        }
    }
}
