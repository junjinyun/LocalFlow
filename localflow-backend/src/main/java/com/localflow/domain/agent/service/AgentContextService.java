package com.localflow.domain.agent.service;

import com.localflow.domain.chat.entity.ChatMessage;
import com.localflow.domain.chat.domain.ChatMessageType;
import com.localflow.domain.chat.repository.ChatMessageRepository;
import com.localflow.domain.memory.entity.ProjectMemory;
import com.localflow.domain.memory.repository.ProjectMemoryRepository;
import com.localflow.domain.memory.service.ProjectMemoryScopeMatcher;
import com.localflow.domain.agent.domain.AgentInputSnapshot.MemoryReference;
import com.localflow.domain.agent.domain.AgentInputSnapshot.FileSelection;
import com.localflow.domain.agent.domain.AgentInputSnapshot.ExcludedFile;
import com.localflow.domain.project.entity.Project;
import com.localflow.domain.provider.config.AiProviderProperties;
import com.localflow.domain.provider.domain.DecisionResult;
import com.localflow.domain.provider.domain.TaskScope;
import com.localflow.domain.workspace.domain.FileCategory;
import com.localflow.domain.workspace.entity.CodeReference;
import com.localflow.domain.workspace.entity.CodeSymbol;
import com.localflow.domain.workspace.entity.ProjectFile;
import com.localflow.domain.workspace.repository.CodeReferenceRepository;
import com.localflow.domain.workspace.repository.CodeSymbolRepository;
import com.localflow.domain.workspace.repository.ProjectFileRepository;
import com.localflow.domain.workspace.service.WorkspaceStorageService;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public class AgentContextService {
    private static final int MAX_CONTEXT_FILES = 8;
    private static final int MAX_DECOMPOSITION_CONTEXT_CHARS = 16_000;
    private static final int MAX_RECENT_MESSAGES = 8;
    private static final int MAX_RECENT_SYSTEM_MESSAGES = 2;
    private static final int MAX_RECENT_MESSAGE_CHARS = 600;
    private static final int MAX_RECENT_CONTEXT_CHARS = 4_000;
    private static final int MIN_CONTEXT_SCORE = 10;
    private static final int MIN_SYMBOL_NAME_LENGTH = 4;
    private static final Set<String> GENERIC_TERMS = Set.of(
            "json", "web", "code", "file", "files", "코드", "파일", "확인", "현재", "기능");
    private static final Set<String> GENERIC_SYMBOLS = Set.of(
            "main", "test", "run", "get", "set", "find", "create", "update", "delete");
    private final ProjectFileRepository fileRepository;
    private final CodeSymbolRepository symbolRepository;
    private final CodeReferenceRepository referenceRepository;
    private final ProjectMemoryRepository memoryRepository;
    private final ChatMessageRepository chatRepository;
    private final WorkspaceStorageService storageService;
    private final AiProviderProperties properties;
    private final ProjectMemoryScopeMatcher memoryScopeMatcher;

    public AgentContextService(ProjectFileRepository fileRepository,
                               CodeSymbolRepository symbolRepository,
                               CodeReferenceRepository referenceRepository,
                               ProjectMemoryRepository memoryRepository,
                               ChatMessageRepository chatRepository,
                               WorkspaceStorageService storageService,
                               AiProviderProperties properties,
                               ProjectMemoryScopeMatcher memoryScopeMatcher) {
        this.fileRepository = fileRepository;
        this.symbolRepository = symbolRepository;
        this.referenceRepository = referenceRepository;
        this.memoryRepository = memoryRepository;
        this.chatRepository = chatRepository;
        this.storageService = storageService;
        this.properties = properties;
        this.memoryScopeMatcher = memoryScopeMatcher;
    }

    public List<ProjectFile> files(String projectId) {
        return fileRepository.findAllByProject_IdOrderByRelativePath(projectId);
    }

    public String buildDecompositionContext(Project project) {
        List<ProjectFile> files = files(project.getId());
        StringBuilder context = new StringBuilder();
        append(context, "프로젝트", project.getName() + "\n설명: " + nullable(project.getDescription()));
        append(context, "전체 적용 프로젝트 기억", globalMemories(project.getId()));
        append(context, "최근 대화", recentMessages(project.getId()));
        append(context, "사용 가능한 태그", files.stream().flatMap(file -> file.getTags().stream())
                .distinct().sorted().toList().toString());
        append(context, "전체 파일 인덱스", files.stream()
                .map(file -> file.getRelativePath() + " tags=" + file.getTags()).toList().toString());
        int limit = Math.min(properties.contextMaxChars(), MAX_DECOMPOSITION_CONTEXT_CHARS);
        return context.substring(0, Math.min(context.length(), limit));
    }

    public ContextSnapshot buildSnapshot(Project project, String prompt,
                                         DecisionResult decision, boolean includeContents) {
        return buildSnapshot(project, prompt, decision, includeContents, properties.contextMaxChars());
    }

    public ContextSnapshot buildSnapshot(Project project, String prompt,
                                         DecisionResult decision, boolean includeContents,
                                         int maxContextChars) {
        List<ProjectFile> files = files(project.getId());
        StringBuilder context = new StringBuilder();
        List<String> contextFiles = new ArrayList<>();
        List<String> truncatedFiles = new ArrayList<>();
        List<ExcludedFile> excludedFiles = new ArrayList<>();
        ContextIndex contextIndex = includeContents
                ? contextIndex(project.getId(), files) : ContextIndex.empty();
        List<ScoredFile> selectedFiles = includeContents
                ? select(files, prompt, decision, contextIndex) : List.of();
        List<String> selectedPaths = new ArrayList<>(selectedFiles.stream()
                .map(value -> value.file().getRelativePath()).toList());
        if (decision.targetPath() != null && !selectedPaths.contains(decision.targetPath())) {
            selectedPaths.add(decision.targetPath());
        }
        Set<String> selectedTags = new LinkedHashSet<>(decision.selectedTags());
        selectedFiles.forEach(value -> selectedTags.addAll(value.file().getTags()));
        List<ProjectMemory> matchedMemories = matchedMemories(project.getId(), decision.actionType(),
                selectedTags, selectedPaths);
        append(context, "프로젝트", project.getName() + "\n설명: " + nullable(project.getDescription()));
        append(context, "관련 프로젝트 기억", memoryText(matchedMemories));
        append(context, "최근 대화", recentMessages(project.getId()));
        append(context, "분해된 작업 단위", taskDescription(decision.taskScopes()));
        append(context, "선택된 파일 태그", decision.selectedTags().toString());
        append(context, "전체 파일 인덱스", files.stream()
                .map(file -> file.getRelativePath() + " tags=" + file.getTags()).toList().toString());
        int metadataLimit = Math.max(1_000, maxContextChars * 2 / 5);
        if (context.length() > metadataLimit) context.setLength(metadataLimit);
        Set<String> selectedPathSet = selectedFiles.stream()
                .map(value -> value.file().getRelativePath()).collect(java.util.stream.Collectors.toSet());
        files.stream().filter(file -> file.getCategory() != FileCategory.DOCUMENT)
                .filter(file -> !selectedPathSet.contains(file.getRelativePath()))
                .forEach(file -> excludedFiles.add(new ExcludedFile(
                        file.getRelativePath(), "관련도 우선순위에서 컨텍스트 대상 밖으로 제외되었습니다.")));
        if (includeContents) {
            boolean inspectionContext = isInspection(decision.actionType());
            for (ScoredFile selected : selectedFiles) {
                ProjectFile file = selected.file();
                if (context.length() >= maxContextChars) {
                    excludedFiles.add(new ExcludedFile(file.getRelativePath(), "컨텍스트 예산이 소진되었습니다."));
                    continue;
                }
                String content = storageService.readText(project.getId(), file.getRelativePath());
                if (inspectionContext) content = withLineNumbers(content);
                int remaining = maxContextChars - context.length();
                if (remaining <= 100) {
                    excludedFiles.add(new ExcludedFile(file.getRelativePath(), "파일 본문을 넣을 예산이 부족합니다."));
                    continue;
                }
                if (content.length() > remaining) {
                    content = content.substring(0, Math.max(0, remaining - 8)) + "\n[잘림]";
                    truncatedFiles.add(file.getRelativePath());
                }
                append(context, "파일: " + file.getRelativePath(), content);
                contextFiles.add(file.getRelativePath());
            }
        }
        String value = context.substring(0, Math.min(context.length(), maxContextChars));
        return new ContextSnapshot(value, contextFiles, matchedMemories.stream()
                .map(memory -> new MemoryReference(memory.getId(), memory.getTitle())).toList(),
                truncatedFiles, excludedFiles, maxContextChars, value.length(),
                selectedFiles.stream().map(ScoredFile::selection).toList());
    }

    public String build(Project project, String prompt, DecisionResult decision, boolean includeContents) {
        return buildSnapshot(project, prompt, decision, includeContents).content();
    }

    private List<ScoredFile> select(List<ProjectFile> files, String prompt, DecisionResult decision,
                                    ContextIndex contextIndex) {
        List<ProjectFile> readable = files.stream()
                .filter(file -> file.getCategory() != FileCategory.DOCUMENT).toList();
        Map<String, ProjectFile> readableById = readable.stream()
                .collect(Collectors.toMap(ProjectFile::getId, file -> file));
        List<TaskScope> scopes = decision.taskScopes().isEmpty()
                ? List.of(new TaskScope(prompt, decision.selectedTags())) : decision.taskScopes();
        List<ScoredFile> primary = readable.stream().map(file -> rank(file, prompt, decision, scopes,
                        contextIndex.symbolsByFile().getOrDefault(file.getId(), List.of())))
                .filter(value -> value.score() >= MIN_CONTEXT_SCORE)
                .sorted(Comparator.comparingInt(ScoredFile::score).reversed()
                        .thenComparing(value -> value.file().getRelativePath()))
                .toList();
        Map<String, ScoredFile> candidates = new LinkedHashMap<>();
        primary.forEach(value -> candidates.put(value.file().getId(), value));
        for (ScoredFile selected : primary) {
            for (ImportRelation relation : contextIndex.relationsByFile()
                    .getOrDefault(selected.file().getId(), List.of())) {
                ProjectFile related = readableById.get(relation.fileId());
                if (related == null) continue;
                int relationScore = Math.max(MIN_CONTEXT_SCORE, Math.min(40, selected.score() / 2));
                ScoredFile relationCandidate = new ScoredFile(related, relationScore,
                        new FileSelection(related.getRelativePath(), relationScore,
                                List.of(relation.reason())));
                candidates.merge(related.getId(), relationCandidate, this::mergeSelection);
            }
        }
        return candidates.values().stream()
                .sorted(Comparator.comparingInt(ScoredFile::score).reversed()
                        .thenComparing(value -> value.file().getRelativePath()))
                .limit(MAX_CONTEXT_FILES).toList();
    }

    private ScoredFile mergeSelection(ScoredFile existing, ScoredFile added) {
        Set<String> reasons = new LinkedHashSet<>(existing.selection().reasons());
        reasons.addAll(added.selection().reasons());
        int score = Math.max(existing.score(), added.score());
        return new ScoredFile(existing.file(), score,
                new FileSelection(existing.file().getRelativePath(), score, List.copyOf(reasons)));
    }

    private ScoredFile rank(ProjectFile file, String prompt, DecisionResult decision,
                            List<TaskScope> scopes, List<String> symbols) {
        boolean dependencyRequested = dependencyRequested(prompt);
        ScoreDetail best = score(file, tokens(prompt), decision.targetPath(), decision.selectedTags(),
                List.of(), dependencyRequested, symbols);
        for (TaskScope scope : scopes) {
            ScoreDetail candidate = score(file, tokens(scope.instruction()), decision.targetPath(), scope.tags(),
                    scope.targetPaths(), dependencyRequested || dependencyRequested(scope.instruction()), symbols);
            if (candidate.score() > best.score()) best = candidate;
        }
        List<String> reasons = best.reasons().isEmpty()
                ? List.of("파일 경로 기준의 안정적인 보조 순위") : best.reasons();
        return new ScoredFile(file, best.score(),
                new FileSelection(file.getRelativePath(), best.score(), reasons));
    }

    private ScoreDetail score(ProjectFile file, Set<String> terms, String targetPath,
                              List<String> selectedTags, List<String> scopeTargetPaths,
                              boolean dependencyRequested,
                              List<String> symbols) {
        String path = file.getRelativePath().toLowerCase(Locale.ROOT);
        int score = 0;
        List<String> reasons = new ArrayList<>();
        if (file.getRelativePath().equals(targetPath)) {
            score += 10_000;
            reasons.add("AI가 지정한 대상 파일과 일치");
        }
        if (scopeTargetPaths.contains(file.getRelativePath())) {
            score += 5_000;
            reasons.add("JEV가 작업 단위의 대상 파일로 선택");
        }
        List<String> matchedTags = selectedTags.stream().filter(file.getTags()::contains).sorted().toList();
        if (!matchedTags.isEmpty()) {
            score += matchedTags.size() * 100;
            reasons.add("선택 태그 일치: " + String.join(", ", matchedTags));
        }
        List<String> matchedTerms = terms.stream().filter(path::contains).sorted().toList();
        if (!matchedTerms.isEmpty()) {
            score += matchedTerms.size() * 10;
            reasons.add("요청 키워드가 경로에 포함: " + String.join(", ", matchedTerms));
        }
        List<String> matchedSymbols = symbols.stream()
                .filter(this::eligibleSymbol)
                .filter(symbol -> terms.stream().anyMatch(term -> matchesSymbol(term, symbol)))
                .distinct().sorted().toList();
        if (!matchedSymbols.isEmpty()) {
            score += matchedSymbols.size() * 30;
            reasons.add("요청에 코드 심볼 일치: " + String.join(", ", matchedSymbols));
        }
        if (path.endsWith("readme.md")) {
            score += 2;
            reasons.add("프로젝트 안내 파일");
        }
        if (isDependencyLock(path)) {
            if (dependencyRequested) {
                score += 50;
                reasons.add("의존성 확인 요청의 lock 파일");
            } else if (!file.getRelativePath().equals(targetPath)) {
                score = 0;
                reasons = new ArrayList<>();
            }
        }
        return new ScoreDetail(score, List.copyOf(reasons));
    }

    private ContextIndex contextIndex(String projectId, List<ProjectFile> files) {
        Map<String, List<String>> symbolsByFile = symbolRepository.findAllByProjectId(projectId).stream()
                .collect(Collectors.groupingBy(CodeSymbol::getProjectFileId,
                        Collectors.mapping(CodeSymbol::getName, Collectors.toList())));
        Map<String, List<ImportRelation>> relations = new LinkedHashMap<>();
        for (CodeReference reference : referenceRepository.findAllByProjectId(projectId)) {
            for (ProjectFile target : resolveImport(reference, files)) {
                if (target.getId().equals(reference.getSourceFileId())) continue;
                addRelation(relations, reference.getSourceFileId(), target.getId(),
                        "import 직접 의존: " + target.getRelativePath());
                addRelation(relations, target.getId(), reference.getSourceFileId(),
                        "import 사용 파일: " + reference.getSourceFilePath());
            }
        }
        return new ContextIndex(symbolsByFile, relations);
    }

    private List<ProjectFile> resolveImport(CodeReference reference, List<ProjectFile> files) {
        String target = reference.getTarget().toLowerCase(Locale.ROOT).replace('\\', '/');
        String sourcePath = reference.getSourceFilePath().replace('\\', '/');
        if (target.startsWith(".")) {
            String parent = sourcePath.contains("/")
                    ? sourcePath.substring(0, sourcePath.lastIndexOf('/') + 1) : "";
            String resolved = normalizePath(parent + target);
            return files.stream().filter(file -> matchesPathTarget(file, resolved)).toList();
        }
        String normalized = target.startsWith("@/") ? target.substring(2)
                : target.replace('.', '/');
        while (!normalized.isBlank()) {
            String candidate = normalized;
            List<ProjectFile> matched = files.stream()
                    .filter(file -> matchesPathTarget(file, candidate)).toList();
            if (!matched.isEmpty()) return matched;
            int separator = normalized.lastIndexOf('/');
            if (separator < 0) break;
            normalized = normalized.substring(0, separator);
        }
        if (target.contains("/") || target.contains(".")) return List.of();
        return files.stream().filter(file -> fileStem(file.getRelativePath()).equals(target)).toList();
    }

    private boolean matchesPathTarget(ProjectFile file, String target) {
        String stem = fileStem(file.getRelativePath());
        return stem.equals(target) || stem.endsWith("/" + target)
                || stem.endsWith("/" + target + "/index");
    }

    private String fileStem(String path) {
        String normalized = path.toLowerCase(Locale.ROOT).replace('\\', '/');
        int dot = normalized.lastIndexOf('.');
        return dot > normalized.lastIndexOf('/') ? normalized.substring(0, dot) : normalized;
    }

    private String normalizePath(String path) {
        List<String> parts = new ArrayList<>();
        for (String part : path.split("/")) {
            if (part.isBlank() || ".".equals(part)) continue;
            if ("..".equals(part)) {
                if (!parts.isEmpty()) parts.remove(parts.size() - 1);
            } else {
                parts.add(part);
            }
        }
        return String.join("/", parts);
    }

    private void addRelation(Map<String, List<ImportRelation>> relations, String sourceId,
                             String targetId, String reason) {
        relations.computeIfAbsent(sourceId, ignored -> new ArrayList<>())
                .add(new ImportRelation(targetId, reason));
    }

    private boolean eligibleSymbol(String symbol) {
        String normalized = symbol.toLowerCase(Locale.ROOT);
        return normalized.length() >= MIN_SYMBOL_NAME_LENGTH && !GENERIC_SYMBOLS.contains(normalized);
    }

    private boolean matchesSymbol(String term, String symbol) {
        String normalized = symbol.toLowerCase(Locale.ROOT);
        return term.equals(normalized)
                || (normalized.length() >= 6 && term.contains(normalized));
    }

    private String taskDescription(List<TaskScope> scopes) {
        if (scopes.isEmpty()) return "(단일 작업)";
        List<String> lines = new ArrayList<>();
        for (int index = 0; index < scopes.size(); index++) {
            TaskScope scope = scopes.get(index);
            lines.add((index + 1) + ". " + scope.instruction() + " tags=" + scope.tags()
                    + " files=" + scope.targetPaths());
        }
        return String.join("\n", lines);
    }

    private Set<String> tokens(String prompt) {
        Set<String> result = new HashSet<>();
        for (String value : prompt.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}_.-]+")) {
            if (value.length() >= 2 && !GENERIC_TERMS.contains(value)) result.add(value);
        }
        return result;
    }

    private boolean dependencyRequested(String prompt) {
        String lower = prompt == null ? "" : prompt.toLowerCase(Locale.ROOT);
        return lower.matches(".*(의존성|라이브러리|dependency|dependencies|package|npm|gradle|maven|lock\\s*파일).*" );
    }

    private boolean isDependencyLock(String path) {
        return path.endsWith("package-lock.json") || path.endsWith("yarn.lock")
                || path.endsWith("pnpm-lock.yaml") || path.endsWith("gradle.lockfile");
    }

    private String globalMemories(String projectId) {
        List<ProjectMemory> values = memoryRepository.findAllByProject_IdAndActiveTrueOrderByUpdatedAtDesc(projectId);
        return memoryText(values.stream().filter(ProjectMemory::isGlobalScope).toList());
    }

    private List<ProjectMemory> matchedMemories(String projectId, String taskType,
                                                Set<String> tags, List<String> files) {
        return memoryRepository.findAllByProject_IdAndActiveTrueOrderByUpdatedAtDesc(projectId).stream()
                .filter(memory -> memoryScopeMatcher.matches(memory, taskType, tags, files))
                .limit(20).toList();
    }

    private String memoryText(List<ProjectMemory> values) {
        if (values.isEmpty()) return "(없음)";
        List<String> lines = new ArrayList<>();
        values.stream().limit(20).forEach(memory ->
                lines.add("[" + memory.getType() + "] " + memory.getTitle() + ": " + memory.getContent()));
        return String.join("\n", lines);
    }

    private String recentMessages(String projectId) {
        List<ChatMessage> values = chatRepository.findAllByProject_IdOrderByCreatedAtAsc(projectId);
        List<String> lines = new ArrayList<>();
        Set<String> seenSystemMessages = new HashSet<>();
        int usedChars = 0;
        int systemMessageCount = 0;
        for (int index = values.size() - 1;
             index >= 0 && lines.size() < MAX_RECENT_MESSAGES;
             index--) {
            ChatMessage message = values.get(index);
            if (message.getType() == ChatMessageType.SYSTEM) {
                String key = normalizeSystemMessage(message.getContent());
                if (systemMessageCount >= MAX_RECENT_SYSTEM_MESSAGES
                        || !seenSystemMessages.add(key)) continue;
                systemMessageCount++;
            }
            String line = "[" + message.getType() + "] "
                    + abbreviate(message.getContent(), MAX_RECENT_MESSAGE_CHARS);
            int remaining = MAX_RECENT_CONTEXT_CHARS - usedChars;
            if (remaining < 80) break;
            line = abbreviate(line, remaining);
            lines.add(0, line);
            usedChars += line.length() + 1;
        }
        return lines.isEmpty() ? "(없음)" : String.join("\n", lines);
    }

    private String normalizeSystemMessage(String value) {
        return value.replaceAll("\\s+", " ").strip().toLowerCase(Locale.ROOT);
    }

    private void append(StringBuilder target, String title, String value) {
        target.append("\n## ").append(title).append('\n').append(value).append('\n');
    }

    private boolean isInspection(String actionType) {
        return "INSPECT_FILES".equals(actionType) || "ANSWER_ONLY".equals(actionType);
    }

    private String withLineNumbers(String content) {
        String[] lines = content.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        StringBuilder numbered = new StringBuilder(content.length() + lines.length * 8);
        for (int index = 0; index < lines.length; index++) {
            if (index > 0) numbered.append('\n');
            numbered.append(index + 1).append(" | ").append(lines[index]);
        }
        return numbered.toString();
    }

    private String nullable(String value) { return value == null || value.isBlank() ? "(없음)" : value; }
    private String abbreviate(String value, int max) {
        if (value.length() <= max) return value;
        if (max <= 1) return "…";
        return value.substring(0, max - 1) + "…";
    }

    public record ContextSnapshot(String content, List<String> files, List<MemoryReference> memories,
                                  List<String> truncatedFiles, List<ExcludedFile> excludedFiles,
                                  int maxChars, int usedChars, List<FileSelection> fileSelections) {
        public ContextSnapshot {
            files = files == null ? List.of() : List.copyOf(files);
            memories = memories == null ? List.of() : List.copyOf(memories);
            truncatedFiles = truncatedFiles == null ? List.of() : List.copyOf(truncatedFiles);
            excludedFiles = excludedFiles == null ? List.of() : List.copyOf(excludedFiles);
            fileSelections = fileSelections == null ? List.of() : List.copyOf(fileSelections);
        }
    }

    private record ScoreDetail(int score, List<String> reasons) { }
    private record ScoredFile(ProjectFile file, int score, FileSelection selection) { }
    private record ImportRelation(String fileId, String reason) { }
    private record ContextIndex(Map<String, List<String>> symbolsByFile,
                                Map<String, List<ImportRelation>> relationsByFile) {
        static ContextIndex empty() { return new ContextIndex(Map.of(), Map.of()); }
    }
}
