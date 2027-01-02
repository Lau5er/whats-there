using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace WhatsThere.Api.Migrations
{
    /// <inheritdoc />
    public partial class PantryGroups : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.AddColumn<string>(
                name: "GroupName",
                table: "PantryItems",
                type: "TEXT",
                nullable: true);
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropColumn(
                name: "GroupName",
                table: "PantryItems");
        }
    }
}
