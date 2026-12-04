package com.localflow.global.security;

import com.localflow.domain.project.repository.ProjectRepository;
import com.localflow.global.error.CustomException;
import com.localflow.global.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class ProjectOwnershipInterceptor implements HandlerInterceptor {
    private static final Pattern PROJECT_PATH = Pattern.compile("^/api/projects/([0-9a-fA-F-]{36})(?:/.*)?$");
    private final AuthProperties properties;
    private final CurrentUserService currentUserService;
    private final ProjectRepository projectRepository;

    public ProjectOwnershipInterceptor(AuthProperties properties, CurrentUserService currentUserService,
                                       ProjectRepository projectRepository) {
        this.properties = properties;
        this.currentUserService = currentUserService;
        this.projectRepository = projectRepository;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!properties.required()) return true;
        Matcher matcher = PROJECT_PATH.matcher(request.getRequestURI());
        if (!matcher.matches()) return true;
        String userId = currentUserService.require().id();
        if (!projectRepository.existsByIdAndOwner_Id(matcher.group(1), userId)) {
            throw new CustomException(ErrorCode.PROJECT_NOT_FOUND);
        }
        return true;
    }
}
