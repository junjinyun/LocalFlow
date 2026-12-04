package com.localflow.global.error;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
    AUTHENTICATION_REQUIRED(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다."),
    EMAIL_ALREADY_EXISTS(HttpStatus.CONFLICT, "이미 사용 중인 이메일입니다."),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "이메일 또는 비밀번호가 올바르지 않습니다."),
    PROJECT_NOT_FOUND(HttpStatus.NOT_FOUND, "프로젝트를 찾을 수 없습니다."),
    PROJECT_SETTINGS_NOT_FOUND(HttpStatus.NOT_FOUND, "프로젝트 설정을 찾을 수 없습니다."),
    PROJECT_FILE_NOT_FOUND(HttpStatus.NOT_FOUND, "프로젝트 파일을 찾을 수 없습니다."),
    CHAT_MESSAGE_NOT_FOUND(HttpStatus.NOT_FOUND, "채팅 메시지를 찾을 수 없습니다."),
    MEMORY_NOT_FOUND(HttpStatus.NOT_FOUND, "프로젝트 기억을 찾을 수 없습니다."),
    MEMORY_CANDIDATE_NOT_FOUND(HttpStatus.NOT_FOUND, "프로젝트 기억 후보를 찾을 수 없습니다."),
    MEMORY_CANDIDATE_ALREADY_REVIEWED(HttpStatus.CONFLICT, "이미 검토된 프로젝트 기억 후보입니다."),
    AGENT_RUN_NOT_FOUND(HttpStatus.NOT_FOUND, "에이전트 실행 기록을 찾을 수 없습니다."),
    INVALID_FILE_PATH(HttpStatus.BAD_REQUEST, "허용되지 않는 파일 경로입니다."),
    UNSUPPORTED_FILE(HttpStatus.BAD_REQUEST, "지원하지 않는 파일 형식입니다."),
    FILE_LIMIT_EXCEEDED(HttpStatus.PAYLOAD_TOO_LARGE, "업로드 파일 제한을 초과했습니다."),
    MULTIPART_UPLOAD_FAILED(HttpStatus.BAD_REQUEST,
            "업로드 요청을 해석하지 못했습니다. 파일 수와 전체 용량을 확인해 주세요."),
    FILE_OPERATION_DENIED(HttpStatus.FORBIDDEN, "프로젝트 설정에서 허용하지 않은 파일 작업입니다."),
    INVALID_RUN_STATUS(HttpStatus.CONFLICT, "현재 상태에서는 요청한 실행 작업을 처리할 수 없습니다."),
    AGENT_RUN_NOT_RETRYABLE(HttpStatus.CONFLICT, "이 실행은 동일한 조건으로 재시도할 수 없습니다."),
    AGENT_RUN_ALREADY_ACTIVE(HttpStatus.CONFLICT, "이 프로젝트에서 이미 AI 작업이 실행 중이거나 승인을 기다리고 있습니다."),
    PROVIDER_NOT_CONFIGURED(HttpStatus.BAD_REQUEST, "선택한 AI 제공자의 환경 변수가 설정되지 않았습니다."),
    AI_MODEL_NOT_SUPPORTED(HttpStatus.BAD_REQUEST, "선택한 AI 모델은 현재 제공자에서 허용되지 않습니다."),
    EXTERNAL_PROVIDER_DENIED(HttpStatus.FORBIDDEN, "로컬 전용 개인정보 설정에서는 외부 AI를 사용할 수 없습니다."),
    REMOTE_OLLAMA_DENIED(HttpStatus.FORBIDDEN,
            "로컬 전용 개인정보 설정에서는 loopback Ollama 주소와 로컬 모델만 사용할 수 있습니다."),
    INVALID_AI_PLAN(HttpStatus.BAD_GATEWAY, "AI가 반환한 파일 작업 계획 형식이 올바르지 않습니다."),
    INVALID_OPERATION_SELECTION(HttpStatus.BAD_REQUEST, "적용할 파일 작업 선택이 올바르지 않습니다."),
    INVALID_TASK_DEPENDENCY(HttpStatus.BAD_REQUEST, "분해된 작업의 ID 또는 의존 관계가 올바르지 않습니다."),
    CONTEXT_BUDGET_EXCEEDED(HttpStatus.BAD_REQUEST, "필수 프롬프트가 AI 모델의 입력 예산을 초과했습니다."),
    VALIDATION_EXECUTION_DISABLED(HttpStatus.SERVICE_UNAVAILABLE,
            "프로젝트 빌드·테스트 검증 실행이 비활성화되어 있습니다."),
    INVALID_VALIDATION_COMMAND(HttpStatus.BAD_REQUEST, "현재 프로젝트에서 허용된 검증 명령이 아닙니다."),
    INVALID_GITHUB_REPOSITORY(HttpStatus.BAD_REQUEST, "공개 GitHub 저장소 HTTPS 주소와 브랜치를 확인해 주세요."),
    GITHUB_IMPORT_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "서버에서 Git을 실행할 수 없습니다."),
    GITHUB_IMPORT_FAILED(HttpStatus.BAD_GATEWAY, "GitHub 저장소를 가져오지 못했습니다. 공개 여부와 브랜치를 확인해 주세요."),
    INVALID_REQUEST(HttpStatus.BAD_REQUEST, "요청 값이 올바르지 않습니다."),
    INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버 내부 오류가 발생했습니다.");

    private final HttpStatus status;
    private final String message;

    ErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }

    public HttpStatus status() { return status; }
    public String message() { return message; }
}
