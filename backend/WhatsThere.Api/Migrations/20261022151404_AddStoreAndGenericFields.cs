using System;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace WhatsThere.Api.Migrations
{
    /// <inheritdoc />
    public partial class AddStoreAndGenericFields : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.AddColumn<DateTime>(
                name: "ExpiryDate",
                table: "ShoppingListItems",
                type: "TEXT",
                nullable: true);

            migrationBuilder.AddColumn<bool>(
                name: "IsGeneric",
                table: "ShoppingListItems",
                type: "INTEGER",
                nullable: false,
                defaultValue: false);

            migrationBuilder.AddColumn<Guid>(
                name: "StoreId",
                table: "ShoppingListItems",
                type: "TEXT",
                nullable: true);

            migrationBuilder.AddColumn<bool>(
                name: "IsGeneric",
                table: "PantryItems",
                type: "INTEGER",
                nullable: false,
                defaultValue: false);

            migrationBuilder.AddColumn<Guid>(
                name: "StoreId",
                table: "PantryItems",
                type: "TEXT",
                nullable: true);

            migrationBuilder.CreateTable(
                name: "Stores",
                columns: table => new
                {
                    Id = table.Column<Guid>(type: "TEXT", nullable: false),
                    Name = table.Column<string>(type: "TEXT", nullable: false),
                    Latitude = table.Column<double>(type: "REAL", nullable: false),
                    Longitude = table.Column<double>(type: "REAL", nullable: false),
                    RadiusMeters = table.Column<int>(type: "INTEGER", nullable: false),
                    BrandColor = table.Column<string>(type: "TEXT", nullable: true),
                    LogoUrl = table.Column<string>(type: "TEXT", nullable: true),
                    CreatedAt = table.Column<DateTime>(type: "TEXT", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_Stores", x => x.Id);
                });

            migrationBuilder.CreateIndex(
                name: "IX_ShoppingListItems_IsGeneric",
                table: "ShoppingListItems",
                column: "IsGeneric");

            migrationBuilder.CreateIndex(
                name: "IX_ShoppingListItems_StoreId",
                table: "ShoppingListItems",
                column: "StoreId");

            migrationBuilder.CreateIndex(
                name: "IX_PantryItems_IsGeneric",
                table: "PantryItems",
                column: "IsGeneric");

            migrationBuilder.CreateIndex(
                name: "IX_PantryItems_StoreId",
                table: "PantryItems",
                column: "StoreId");

            migrationBuilder.CreateIndex(
                name: "IX_Stores_Name",
                table: "Stores",
                column: "Name",
                unique: true);

            migrationBuilder.AddForeignKey(
                name: "FK_PantryItems_Stores_StoreId",
                table: "PantryItems",
                column: "StoreId",
                principalTable: "Stores",
                principalColumn: "Id",
                onDelete: ReferentialAction.SetNull);

            migrationBuilder.AddForeignKey(
                name: "FK_ShoppingListItems_Stores_StoreId",
                table: "ShoppingListItems",
                column: "StoreId",
                principalTable: "Stores",
                principalColumn: "Id",
                onDelete: ReferentialAction.SetNull);
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropForeignKey(
                name: "FK_PantryItems_Stores_StoreId",
                table: "PantryItems");

            migrationBuilder.DropForeignKey(
                name: "FK_ShoppingListItems_Stores_StoreId",
                table: "ShoppingListItems");

            migrationBuilder.DropTable(
                name: "Stores");

            migrationBuilder.DropIndex(
                name: "IX_ShoppingListItems_IsGeneric",
                table: "ShoppingListItems");

            migrationBuilder.DropIndex(
                name: "IX_ShoppingListItems_StoreId",
                table: "ShoppingListItems");

            migrationBuilder.DropIndex(
                name: "IX_PantryItems_IsGeneric",
                table: "PantryItems");

            migrationBuilder.DropIndex(
                name: "IX_PantryItems_StoreId",
                table: "PantryItems");

            migrationBuilder.DropColumn(
                name: "ExpiryDate",
                table: "ShoppingListItems");

            migrationBuilder.DropColumn(
                name: "IsGeneric",
                table: "ShoppingListItems");

            migrationBuilder.DropColumn(
                name: "StoreId",
                table: "ShoppingListItems");

            migrationBuilder.DropColumn(
                name: "IsGeneric",
                table: "PantryItems");

            migrationBuilder.DropColumn(
                name: "StoreId",
                table: "PantryItems");
        }
    }
}
