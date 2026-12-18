package com.fortuneboot.factory.fortune.factory;

import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.domain.entity.fortune.FortuneBookEntity;
import com.fortuneboot.factory.fortune.model.FortuneBookModel;
import com.fortuneboot.repository.fortune.FortuneBookRepo;
import com.fortuneboot.repository.fortune.FortuneGroupRepo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * 账本工厂
 * @author zhangchi118
 * @date 2024/11/29 16:09
 **/
@Component
public class FortuneBookFactory {

    private final FortuneBookRepo fortuneBookRepo;
    private final FortuneGroupRepo fortuneGroupRepo;

    public FortuneBookFactory(FortuneBookRepo fortuneBookRepo) {
        this(fortuneBookRepo, null);
    }

    @Autowired
    public FortuneBookFactory(FortuneBookRepo fortuneBookRepo, FortuneGroupRepo fortuneGroupRepo) {
        this.fortuneBookRepo = fortuneBookRepo;
        this.fortuneGroupRepo = fortuneGroupRepo;
    }

    public FortuneBookModel loadById(Long bookId) {
        FortuneBookEntity fortuneBookEntity = fortuneBookRepo.getById(bookId);
        if (Objects.isNull(fortuneBookEntity)) {
            throw new ApiException(ErrorCode.Business.COMMON_OBJECT_NOT_FOUND, bookId, "账本");
        }
        return new FortuneBookModel(fortuneBookEntity, fortuneBookRepo, fortuneGroupRepo);
    }

    public FortuneBookModel create() {
        return new FortuneBookModel(fortuneBookRepo, fortuneGroupRepo);
    }
}
