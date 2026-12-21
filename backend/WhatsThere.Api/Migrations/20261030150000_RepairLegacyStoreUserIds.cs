using Microsoft.EntityFrameworkCore.Infrastructure;
using Microsoft.EntityFrameworkCore.Migrations;
using WhatsThere.Api.Data;

#nullable disable

namespace WhatsThere.Api.Migrations;

[DbContext(typeof(AppDbContext))]
[Migration("20261030150000_RepairLegacyStoreUserIds")]
public partial class RepairLegacyStoreUserIds : Migration
{
    protected override void Up(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.Sql(
            """
            UPDATE Stores
            SET UserId = '00000000-0000-0000-0000-000000000000'
            WHERE length(UserId) != 36
               OR UserId NOT GLOB '????????-????-????-????-????????????';
            """);
    }

    protected override void Down(MigrationBuilder migrationBuilder)
    {
    }
}
