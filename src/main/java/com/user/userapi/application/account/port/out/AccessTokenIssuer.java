package com.user.userapi.application.account.port.out;

import com.user.userapi.domain.account.SessionId;
import com.user.userapi.domain.employee.EmployeeId;
import java.time.Instant;

/** Emite o access token assinado (JWT no adaptador), só com funcional, sessão e datas (R002-07). */
public interface AccessTokenIssuer {

    String issue(EmployeeId subject, SessionId sessionId, Instant issuedAt, Instant expiresAt);
}
