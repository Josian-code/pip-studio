package com.pip.studio.module.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.account.entity.TbWorkspaceCredential;
import com.pip.studio.module.account.model.dto.CredentialStorageMetadataDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * Workspace 凭据表 Mapper。
 */
@Mapper
public interface TbWorkspaceCredentialMapper extends BaseMapper<TbWorkspaceCredential> {
    /** 按空间和引用锁定完整凭据，调用方必须已持有对应账号锁。 */
    TbWorkspaceCredential lockCredential(@Param("workspaceId") Long workspaceId, @Param("credentialRef") String credentialRef);

    /** 普通查询只读取存储元信息，不读取秘密列。 */
    CredentialStorageMetadataDTO storageMetadata(@Param("workspaceId") Long workspaceId, @Param("credentialRef") String credentialRef);
}
