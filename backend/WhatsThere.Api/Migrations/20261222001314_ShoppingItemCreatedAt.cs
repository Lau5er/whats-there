using System;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace WhatsThere.Api.Migrations
{
    /// <inheritdoc />
    public partial class ShoppingItemCreatedAt : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.AddColumn<DateTime>(
                name: "CreatedAt",
                table: "ShoppingListItems",
                type: "TEXT",
                nullable: false,
                defaultValue: new DateTime(1, 1, 1, 0, 0, 0, 0, DateTimeKind.Unspecified));

            // Best guess for existing items: their last change.
            migrationBuilder.Sql("UPDATE ShoppingListItems SET CreatedAt = UpdatedAt;");
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropColumn(
                name: "CreatedAt",
                table: "ShoppingListItems");
        }
    }
}
