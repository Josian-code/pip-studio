package com.pip.studio.module.account.model.dto;


/** 复盘查询的可见身份，仅包含当前空间的账号展示字段。 */
public record OperationAccountDTO(Long accountId, int identityVersion, String platformKey,
                                  String platformName, String accountName) {}
