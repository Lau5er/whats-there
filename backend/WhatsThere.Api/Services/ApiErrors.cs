using WhatsThere.Generated;

namespace WhatsThere.Api.Services;

// Error bodies with a stable code (see ErrorResponse.code in openapi.yaml) that the apps translate.
public static class ApiErrors
{
    public static ErrorResponse Of(string code, string title, int status = StatusCodes.Status400BadRequest) =>
        new() { Code = code, Title = title, Status = status };

    public static ErrorResponse UsernameTaken => Of("username_taken", "Username already exists", StatusCodes.Status409Conflict);
    public static ErrorResponse InviteInvalid => Of("invite_invalid", "Invalid, used or expired invite code");
}
