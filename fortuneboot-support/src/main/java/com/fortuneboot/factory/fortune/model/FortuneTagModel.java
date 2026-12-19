package com.fortuneboot.factory.fortune.model;

import cn.hutool.core.bean.BeanUtil;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.FortuneTagAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneTagModifyCommand;
import com.fortuneboot.domain.entity.fortune.FortuneTagEntity;
import com.fortuneboot.repository.fortune.FortuneTagRepo;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * 账本标签模型
 *
 * @author zhangchi118
 * @date 2024/12/11 16:17
 **/
@Data
@EqualsAndHashCode(callSuper = true)
public class FortuneTagModel extends FortuneTagEntity {

    private FortuneTagRepo fortuneTagRepo;

    public FortuneTagModel(FortuneTagRepo repository) {
        this.fortuneTagRepo = repository;
    }

    public FortuneTagModel(FortuneTagEntity entity, FortuneTagRepo repository) {
        if (Objects.nonNull(entity)) {
            BeanUtil.copyProperties(entity, this);
        }
        this.fortuneTagRepo = repository;
    }

    public void loadAddCommand(FortuneTagAddCommand command) {
        if (Objects.nonNull(command)) {
            BeanUtil.copyProperties(command, this, "tagId");
        }
    }

    public void checkTagExist() {
        FortuneTagEntity existTag = fortuneTagRepo.getByBookIdAndName(this.getBookId(), this.getTagName());
        if (Objects.nonNull(existTag) && !Objects.equals(existTag.getTagId(), this.getTagId())) {
            ErrorCode.Business business;
            if (existTag.getRecycleBin()) {
                business = ErrorCode.Business.TAG_ADD_EXIST_IN_RECYCLE_BIN;
            } else {
                business = ErrorCode.Business.TAG_ADD_EXIST;
            }
            throw new ApiException(business, this.getTagName());
        }
    }

    public void loadModifyCommand(FortuneTagModifyCommand command) {
        if (Objects.isNull(command)) {
            return;
        }
        BeanUtil.copyProperties(command, this, "tagId", "parentId", "bookId");
    }

    public void checkBookId(Long bookId) {
        if (!Objects.equals(this.getBookId(), bookId)) {
            throw new ApiException(ErrorCode.Business.TAG_NOT_MATCH_BOOK);
        }
    }

    public void checkHeight() {
        Long pId = this.getParentId();
        int height = 1;
        Set<Long> visited = new HashSet<>();
        while (pId != null && pId != -1) {
            if (height >= 3 || !visited.add(pId)) {
                throw new ApiException(ErrorCode.Business.TAG_HEIGHT_EXCEEDS_THREE);
            }
            FortuneTagEntity parent = fortuneTagRepo.getById(pId);
            if (parent == null || !Objects.equals(parent.getBookId(), this.getBookId())) {
                throw new ApiException(ErrorCode.Business.TAG_NOT_MATCH_BOOK);
            }
            if (Boolean.TRUE.equals(parent.getRecycleBin())) {
                throw new ApiException(ErrorCode.Business.TAG_PARENT_IN_RECYCLE, parent.getTagName());
            }
            pId = parent.getParentId();
            height++;
        }
    }

    public void checkParentId(Long parentId) {
        if (!Objects.equals(this.getParentId(), parentId)) {
            throw new ApiException(ErrorCode.Business.TAG_PARENT_NOT_SUPPORT_MODIFY);
        }
    }

    public void checkParentInRecycleBin() {
        Long pId = this.getParentId();
        Set<Long> visited = new HashSet<>();
        while (pId != null && pId != -1) {
            if (!visited.add(pId)) {
                break;
            }
            FortuneTagEntity parent = fortuneTagRepo.getById(pId);
            if (parent == null) {
                break;
            }
            if (Boolean.TRUE.equals(parent.getRecycleBin())) {
                throw new ApiException(ErrorCode.Business.TAG_PARENT_IN_RECYCLE, parent.getTagName());
            }
            pId = parent.getParentId();
        }
    }

    public void checkParentDisabled() {
        Long pId = this.getParentId();
        Set<Long> visited = new HashSet<>();
        while (pId != null && pId != -1) {
            if (!visited.add(pId)) {
                break;
            }
            FortuneTagEntity parent = fortuneTagRepo.getById(pId);
            if (parent == null) {
                break;
            }
            if (Boolean.FALSE.equals(parent.getEnable())) {
                throw new ApiException(ErrorCode.Business.COMMON_UNSUPPORTED_OPERATION,
                        "父级标签【" + parent.getTagName() + "】已停用，请先启用父级标签");
            }
            pId = parent.getParentId();
        }
    }
}
