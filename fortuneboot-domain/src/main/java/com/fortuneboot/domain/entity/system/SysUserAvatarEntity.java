package com.fortuneboot.domain.entity.system;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户头像独立二进制存储表（避免污染 sys_user 行与 CacheCenter.userCache 内存缓存）
 */
@Data
@TableName("sys_user_avatar")
@Schema(title = "SysUserAvatarEntity", description = "用户头像独立二进制存储表")
public class SysUserAvatarEntity {

    @Schema(description = "头像唯一文件名（主键）")
    @TableId(value = "file_name", type = IdType.INPUT)
    private String fileName;

    @Schema(description = "上传用户ID")
    @TableField("user_id")
    private Long userId;

    @Schema(description = "安全光栅图片 MIME 类型")
    @TableField("content_type")
    private String contentType;

    @Schema(description = "文件字节大小")
    @TableField("file_size")
    private Long fileSize;

    @Schema(description = "文件内容 64 位小写 SHA-256 摘要（ETag）")
    @TableField("sha256")
    private String sha256;

    @Schema(description = "头像二进制字节数组")
    @TableField("file_data")
    private byte[] fileData;

    @Schema(description = "创建时间")
    @TableField("create_time")
    private LocalDateTime createTime;
}
