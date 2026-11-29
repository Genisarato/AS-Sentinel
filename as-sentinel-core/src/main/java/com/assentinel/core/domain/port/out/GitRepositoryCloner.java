package com.assentinel.core.domain.port.out;

import com.assentinel.core.domain.model.RepositorySource;

import java.nio.file.Path;

public interface GitRepositoryCloner {
    Path prepareWorkspace(RepositorySource source);
}
