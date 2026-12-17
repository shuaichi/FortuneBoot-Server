package com.fortuneboot.service.fortune;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.fortuneboot.common.core.page.PageDTO;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.command.fortune.FortuneGoodsKeeperAddCommand;
import com.fortuneboot.domain.command.fortune.FortuneGoodsKeeperModifyCommand;
import com.fortuneboot.domain.entity.fortune.FortuneCategoryEntity;
import com.fortuneboot.domain.entity.fortune.FortuneGoodsKeeperEntity;
import com.fortuneboot.domain.entity.fortune.FortuneTagEntity;
import com.fortuneboot.domain.query.fortune.FortuneGoodsKeeperQuery;
import com.fortuneboot.domain.vo.fortune.FortuneGoodsKeeperStatisticsVo;
import com.fortuneboot.domain.vo.fortune.FortuneGoodsKeeperVo;
import com.fortuneboot.factory.fortune.factory.FortuneGoodsKeeperFactory;
import com.fortuneboot.factory.fortune.model.FortuneGoodsKeeperModel;
import com.fortuneboot.repository.fortune.FortuneCategoryRepo;
import com.fortuneboot.repository.fortune.FortuneGoodsKeeperRepo;
import com.fortuneboot.repository.fortune.FortuneTagRepo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 归物
 *
 * @author zhangchi118
 * @date 2025/5/6 10:58
 **/
@Slf4j
@Service
@RequiredArgsConstructor
public class FortuneGoodsKeeperService {

    private final FortuneGoodsKeeperFactory fortuneGoodsKeeperFactory;

    private final FortuneGoodsKeeperRepo fortuneGoodsKeeperRepo;

    private final FortuneCategoryRepo fortuneCategoryRepo;

    private final FortuneTagRepo fortuneTagRepo;

    public PageDTO<FortuneGoodsKeeperVo> getPage(FortuneGoodsKeeperQuery query) {
        IPage<FortuneGoodsKeeperEntity> page = fortuneGoodsKeeperRepo.page(query.toPage(), query.addQueryCondition());
        List<FortuneGoodsKeeperVo> records = page.getRecords().stream().map(FortuneGoodsKeeperVo::new).toList();
        this.fillCategory(records);
        this.fillTag(records);
        return new PageDTO<>(records, page.getTotal());
    }

    private void fillCategory(List<FortuneGoodsKeeperVo> dataList) {
        List<Long> idList = dataList.stream().map(FortuneGoodsKeeperVo::getCategoryId).toList();
        if (CollectionUtils.isEmpty(idList)) {
            return;
        }
        List<FortuneCategoryEntity> categoryEntityList = fortuneCategoryRepo.getByIds(idList);
        Map<Long, String> map = categoryEntityList.stream()
                .collect(Collectors.toMap(FortuneCategoryEntity::getCategoryId, FortuneCategoryEntity::getCategoryName));
        dataList.forEach(data -> data.setCategoryName(map.get(data.getCategoryId())));
    }

    private void fillTag(List<FortuneGoodsKeeperVo> dataList) {
        List<Long> idList = dataList.stream().map(FortuneGoodsKeeperVo::getTagId).toList();
        if (CollectionUtils.isEmpty(idList)) {
            return;
        }
        List<FortuneTagEntity> tagEntityList = fortuneTagRepo.getByIds(idList);
        Map<Long, String> map = tagEntityList.stream()
                .collect(Collectors.toMap(FortuneTagEntity::getTagId, FortuneTagEntity::getTagName));
        dataList.forEach(data -> data.setTagName(map.get(data.getTagId())));
    }

    private void validateCategoryAndTagBelongToBook(Long bookId, Long categoryId, Long tagId) {
        if (Objects.nonNull(categoryId)) {
            FortuneCategoryEntity category = fortuneCategoryRepo.getById(categoryId);
            if (category == null || !Objects.equals(category.getBookId(), bookId)) {
                throw new ApiException(ErrorCode.Business.CATEGORY_NOT_MATCH_BOOK);
            }
        }
        if (Objects.nonNull(tagId)) {
            FortuneTagEntity tag = fortuneTagRepo.getById(tagId);
            if (tag == null || !Objects.equals(tag.getBookId(), bookId)) {
                throw new ApiException(ErrorCode.Business.TAG_NOT_MATCH_BOOK);
            }
        }
    }

    public void add(FortuneGoodsKeeperAddCommand addCommand) {
        this.validateCategoryAndTagBelongToBook(addCommand.getBookId(), addCommand.getCategoryId(), addCommand.getTagId());
        FortuneGoodsKeeperModel model = fortuneGoodsKeeperFactory.create();
        model.checkStatus(addCommand.getStatus());
        model.checkRetiredDate(addCommand.getStatus(), addCommand.getRetiredDate());
        model.loadAddCommand(addCommand);
        model.insert();
    }

    public void modify(FortuneGoodsKeeperModifyCommand modifyCommand) {
        FortuneGoodsKeeperModel model = fortuneGoodsKeeperFactory.loadById(modifyCommand.getGoodsKeeperId());
        model.checkBookId(modifyCommand.getBookId());
        this.validateCategoryAndTagBelongToBook(modifyCommand.getBookId(), modifyCommand.getCategoryId(), modifyCommand.getTagId());
        model.checkStatus(modifyCommand.getStatus());
        model.checkRetiredDate(modifyCommand.getStatus(), modifyCommand.getRetiredDate());
        model.loadModifyCommand(modifyCommand);
        if (Objects.equals(model.getStatus(), com.fortuneboot.common.enums.fortune.GoodsKeeperStatusEnum.ACTIVE.getValue())) {
            model.setRetiredDate(null);
            model.setSoldPrice(null);
        } else if (!Objects.equals(model.getStatus(), com.fortuneboot.common.enums.fortune.GoodsKeeperStatusEnum.SOLD.getValue())) {
            model.setSoldPrice(null);
        }
        model.updateById();
    }

    public void remove(Long bookId, Long goodsKeeperId) {
        FortuneGoodsKeeperModel model = fortuneGoodsKeeperFactory.loadById(goodsKeeperId);
        model.checkBookId(bookId);
        model.deleteById();
    }

    public FortuneGoodsKeeperStatisticsVo getGoodsKeeperStatistics(Long bookId) {
        return fortuneGoodsKeeperRepo.getGoodsKeeperStatistics(bookId);
    }
}
