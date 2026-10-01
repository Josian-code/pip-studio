package com.pip.studio.module.content.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreativeBriefIssueEnum;
import com.pip.studio.common.enums.CreativeRequirementFieldEnum;
import com.pip.studio.common.enums.CreativeRequirementOriginEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.AccountProfileSnapshotDTO;
import com.pip.studio.module.account.model.dto.AccountProfileSpecDTO;
import com.pip.studio.module.content.model.dto.CreativeRequirementMergeDTO;
import com.pip.studio.module.content.model.dto.CreativeRequirementsDTO;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.IllformedLocaleException;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** 临时创作条件的规范化和可解释合并；不写画像、不拼 Prompt、不调用模型。 */
@Service
@RequiredArgsConstructor
public class CreativeRequirementService {
    private final Validator validator;

    /**
     * 校验并规范化本次条件，保留 null 继承与空值清空的差别。
     *
     * @param value 可空的用户条件
     * @return 规范化条件，无持久化及外部副作用
     */
    public CreativeRequirementsDTO normalize(CreativeRequirementsDTO value) {
        var input = value == null ? CreativeRequirementsDTO.empty() : value;
        if (!validator.validate(input).isEmpty()) {
            throw new BusinessException(Code.CREATIVE_BRIEF_INVALID);
        }
        String language = trim(input.languageTag());
        if (language != null && !language.isEmpty()) {
            try {
                language = new Locale.Builder().setLanguageTag(language).build().toLanguageTag();
            } catch (IllformedLocaleException exception) {
                throw new BusinessException(Code.CREATIVE_BRIEF_INVALID, "语言标签不合法");
            }
        }
        return new CreativeRequirementsDTO(trim(input.positioning()), trim(input.audience()), trim(input.domain()),
                language, trim(input.writingPersona()), trim(input.writingStyle()), trim(input.visualStyle()),
                trim(input.tone()), trim(input.notes()), normalizeList(input.topics()), normalizeList(input.avoidTerms()),
                normalizeList(input.mustPreserve()), input.widthPx(), input.heightPx(), input.imageCount(),
                input.requestTranscript());
    }

    /**
     * 合并本次明确要求与服务端画像快照；保留项合并，其余软偏好允许本次覆盖。
     *
     * @param input 已规范化的本次要求
     * @param snapshot 服务器采用的画像，通用模式为空
     * @return 有效条件、来源及字面冲突；不表示平台硬约束已通过
     */
    public CreativeRequirementMergeDTO merge(CreativeRequirementsDTO input, AccountProfileSnapshotDTO snapshot) {
        var account = snapshot == null ? null : snapshot.profile();
        var inherited = accountRequirements(account);
        List<CreativeRequirementMergeDTO.FieldOrigin> origins = new ArrayList<>();
        List<String> preserve = Stream.concat(list(inherited.mustPreserve()).stream(), list(input.mustPreserve()).stream())
                .distinct().toList();
        var preserveOrigin = list(inherited.mustPreserve()).isEmpty()
                ? (input.mustPreserve() == null ? CreativeRequirementOriginEnum.DEFAULT : CreativeRequirementOriginEnum.USER)
                : (list(input.mustPreserve()).isEmpty() ? CreativeRequirementOriginEnum.ACCOUNT : CreativeRequirementOriginEnum.COMBINED);
        origins.add(new CreativeRequirementMergeDTO.FieldOrigin(CreativeRequirementFieldEnum.MUST_PRESERVE, preserveOrigin, true));
        var effective = new CreativeRequirementsDTO(
                choose(CreativeRequirementFieldEnum.POSITIONING, input.positioning(), inherited.positioning(), "", origins),
                choose(CreativeRequirementFieldEnum.AUDIENCE, input.audience(), inherited.audience(), "", origins),
                choose(CreativeRequirementFieldEnum.DOMAIN, input.domain(), inherited.domain(), "", origins),
                choose(CreativeRequirementFieldEnum.LANGUAGE_TAG, input.languageTag(), inherited.languageTag(), "", origins),
                choose(CreativeRequirementFieldEnum.WRITING_PERSONA, input.writingPersona(), inherited.writingPersona(), "", origins),
                choose(CreativeRequirementFieldEnum.WRITING_STYLE, input.writingStyle(), inherited.writingStyle(), "", origins),
                choose(CreativeRequirementFieldEnum.VISUAL_STYLE, input.visualStyle(), inherited.visualStyle(), "", origins),
                choose(CreativeRequirementFieldEnum.TONE, input.tone(), inherited.tone(), "", origins),
                choose(CreativeRequirementFieldEnum.NOTES, input.notes(), inherited.notes(), "", origins),
                choose(CreativeRequirementFieldEnum.TOPICS, input.topics(), inherited.topics(), List.of(), origins),
                choose(CreativeRequirementFieldEnum.AVOID_TERMS, input.avoidTerms(), inherited.avoidTerms(), List.of(), origins),
                preserve,
                choose(CreativeRequirementFieldEnum.WIDTH_PX, input.widthPx(), null, null, origins),
                choose(CreativeRequirementFieldEnum.HEIGHT_PX, input.heightPx(), null, null, origins),
                choose(CreativeRequirementFieldEnum.IMAGE_COUNT, input.imageCount(), null, null, origins),
                input.requestTranscript());
        List<CreativeBriefIssueEnum> issues = new ArrayList<>();
        if ((effective.widthPx() == null) != (effective.heightPx() == null)) {
            issues.add(CreativeBriefIssueEnum.DIMENSIONS_INCOMPLETE);
        }
        // 仅发现字面包含的冲突；不把本地检查冒充事实核验或语义审核。
        if (preserve.stream().map(value -> value.toLowerCase(Locale.ROOT))
                .anyMatch(value -> effective.avoidTerms().stream()
                        .map(term -> term.toLowerCase(Locale.ROOT)).anyMatch(value::contains))) {
            issues.add(CreativeBriefIssueEnum.PRESERVATION_CONFLICT);
        }
        return new CreativeRequirementMergeDTO(effective, List.copyOf(origins), List.copyOf(issues));
    }

    private CreativeRequirementsDTO accountRequirements(AccountProfileSpecDTO account) {
        if (account == null) {
            return CreativeRequirementsDTO.empty();
        }
        var limits = account.constraints();
        return new CreativeRequirementsDTO(account.positioning(), account.audience(), account.domain(), account.languageTag(),
                account.writingPersona(), account.writingStyle(), account.visualStyle(),
                limits == null ? null : limits.tone(), limits == null ? null : limits.notes(), account.topics(),
                limits == null ? null : limits.avoidTerms(), limits == null ? null : limits.mustPreserve(), null, null, null);
    }

    private <T> T choose(CreativeRequirementFieldEnum field, T user, T account, T neutral,
                         List<CreativeRequirementMergeDTO.FieldOrigin> origins) {
        boolean inherited = account != null && !(account instanceof String text && text.isBlank())
                && !(account instanceof List<?> values && values.isEmpty());
        var origin = user != null ? CreativeRequirementOriginEnum.USER
                : inherited ? CreativeRequirementOriginEnum.ACCOUNT : CreativeRequirementOriginEnum.DEFAULT;
        origins.add(new CreativeRequirementMergeDTO.FieldOrigin(field, origin, false));
        return user != null ? user : inherited ? account : neutral;
    }

    private List<String> normalizeList(List<String> values) {
        return values == null ? null : values.stream().map(String::strip).distinct().toList();
    }

    private List<String> list(List<String> values) {
        return values == null ? List.of() : values;
    }

    private String trim(String value) {
        return value == null ? null : value.strip();
    }
}
