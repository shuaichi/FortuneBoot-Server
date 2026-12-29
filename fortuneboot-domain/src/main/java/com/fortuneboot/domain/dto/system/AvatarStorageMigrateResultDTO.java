package com.fortuneboot.domain.dto.system;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 超管一键迁移存量头像结果回执
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "存量头像一键迁移结果回执")
public class AvatarStorageMigrateResultDTO {

    @Schema(description = "迁移目标存储模式（DATABASE / LOCAL_DISK）")
    private String targetMode;

    @Schema(description = "迁移目标存储位置说明")
    private String targetLocation;

    @Schema(description = "扫描发现的唯一存量头像总数")
    private int scannedCount;

    @Schema(description = "本次新迁移写入目标介质的头像数")
    private int migratedCount;

    @Schema(description = "目标介质中已存在而跳过的头像数")
    private int skippedExistingCount;

    @Schema(description = "迁移失败的头像数")
    private int failedCount;
}
