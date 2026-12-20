package com.pip.studio.module.content.service.production;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pip.studio.module.content.model.dto.CreativeSourceConflictDTO;
import com.pip.studio.module.content.model.dto.CreativeFactDecisionDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceSnapshotDTO;
import java.util.List;
import java.util.Objects;

/** 从已核对的来源快照选出用户指定的证据。选择不唯一时不代替用户判断。 */
@JsonInclude(JsonInclude.Include.NON_NULL)
record FactDecisionPrompt(String conflictKey, Integer selectedSourceOrdinal, String resolutionNote,
                          String factType, String factKey, String selectedValue, String evidenceText) {
    static List<FactDecisionPrompt> resolve(List<CreativeFactDecisionDTO> decisions, CreativeSourceSnapshotDTO snapshot) {
        return decisions.stream().map(decision -> {
            var conflicts = snapshot == null ? List.<CreativeSourceConflictDTO>of()
                    : snapshot.conflicts().stream().filter(item -> Objects.equals(item.conflictKey(), decision.conflictKey())).toList();
            var ordinal = decision.selectedSourceOrdinal();
            if (conflicts.size() != 1) return new FactDecisionPrompt(decision.conflictKey(), ordinal,
                    decision.resolutionNote(), null, null, null, null);
            var conflict = conflicts.getFirst();
            var matches = conflict.alternatives().stream().filter(item -> Objects.equals(item.sourceOrdinal(), ordinal)).toList();
            var match = matches.size() == 1 ? matches.getFirst() : null;
            return new FactDecisionPrompt(decision.conflictKey(), ordinal, decision.resolutionNote(),
                    conflict.factType(), conflict.factKey(), match == null ? null : match.value(),
                    match == null ? null : match.evidenceText());
        }).toList();
    }
}
