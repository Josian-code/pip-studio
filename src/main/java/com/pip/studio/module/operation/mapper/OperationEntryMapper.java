package com.pip.studio.module.operation.mapper;

import com.pip.studio.module.account.model.dto.OperationAccountDTO;
import com.pip.studio.module.operation.model.dto.AnalyticsWriteDTO.Post;
import com.pip.studio.module.operation.model.dto.AnalyticsWriteDTO.Previous;
import com.pip.studio.module.operation.model.dto.AnalyticsWriteDTO.Snapshot;
import com.pip.studio.module.operation.model.form.AnalyticsForm.Entry;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.util.List;

/** 对同一账号的写入由账号行锁串行化，分组变更使用事务锁和版本检查。 */
@Mapper
public interface OperationEntryMapper {
    void lockGroup(@Param("key") String key);

    List<Post> match(@Param("workspaceId") long workspaceId, @Param("accounts") List<OperationAccountDTO> accounts,
                     @Param("postId") Long postId, @Param("externalId") String externalId, @Param("through") LocalDate through);

    List<Post> reportPosts(@Param("workspaceId") long workspaceId, @Param("accounts") List<OperationAccountDTO> accounts,
                           @Param("ids") List<Long> ids, @Param("externalIds") List<String> externalIds);

    List<Post> members(@Param("workspaceId") long workspaceId, @Param("groupId") Long groupId,
                       @Param("contentId") Long contentId, @Param("accounts") List<OperationAccountDTO> accounts);

    Previous previous(@Param("row") Entry entry, @Param("postId") Long postId);

    int write(@Param("rows") List<Snapshot> rows, @Param("source") long source, @Param("operator") long operator);

    int relink(@Param("workspaceId") long workspaceId, @Param("post") Post post, @Param("groupId") long groupId,
               @Param("contentId") Long contentId, @Param("platform") String platform, @Param("operator") long operator);

    int revoke(@Param("workspaceId") long workspaceId, @Param("source") long source, @Param("account") OperationAccountDTO account,
               @Param("operator") long operator);
}
