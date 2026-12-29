package com.fortuneboot.domain.dto.system;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 超管专属头像存储策略与存量统计响应对象
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "头像存储策略与存量统计")
public class AvatarStorageConfigDTO {

    @Schema(description = "当前激活存储模式（DATABASE / LOCAL_DISK）")
    private String storageMode;

    @Schema(description = "不可逃逸的安全根目录前缀（由环境变量 FILE_BASE_DIR 决定，只读）")
    private String baseRootDir;

    @Schema(description = "当前配置的相对子目录（默认 attachment/avatar）")
    private String diskSubDir;

    @Schema(description = "当前磁盘模式实际落盘绝对目录")
    private String effectiveDiskDir;

    @Schema(description = "历史旧版头像兼容目录（/profile/avatar）")
    private String legacyDiskDir;

    @Schema(description = "数据库 sys_user_avatar 表中已存头像数量")
    private long dbAvatarCount;

    @Schema(description = "当前配置磁盘子目录中已存头像文件数量")
    private long diskAvatarCount;

    @Schema(description = "历史旧版磁盘目录中存量头像文件数量")
    private long legacyDiskAvatarCount;
}
