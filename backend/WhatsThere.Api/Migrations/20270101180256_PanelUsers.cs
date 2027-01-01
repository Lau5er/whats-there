using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace WhatsThere.Api.Migrations
{
    /// <inheritdoc />
    public partial class PanelUsers : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.AddColumn<bool>(
                name: "IsPanel",
                table: "Users",
                type: "INTEGER",
                nullable: false,
                defaultValue: false);

            // Panels set up before this column existed: "Panel-" and six characters of the firmware's alphabet.
            migrationBuilder.Sql(
                """
                UPDATE Users SET IsPanel = 1, IsAdmin = 0
                WHERE Username GLOB 'Panel-[A-HJ-NP-Z2-9][A-HJ-NP-Z2-9][A-HJ-NP-Z2-9][A-HJ-NP-Z2-9][A-HJ-NP-Z2-9][A-HJ-NP-Z2-9]';
                """);
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropColumn(
                name: "IsPanel",
                table: "Users");
        }
    }
}
