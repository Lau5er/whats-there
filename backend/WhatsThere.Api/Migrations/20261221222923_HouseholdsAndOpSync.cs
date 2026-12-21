using System;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace WhatsThere.Api.Migrations
{
    /// <inheritdoc />
    public partial class HouseholdsAndOpSync : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.CreateTable(
                name: "Households",
                columns: table => new
                {
                    Id = table.Column<Guid>(type: "TEXT", nullable: false),
                    Name = table.Column<string>(type: "TEXT", nullable: false),
                    CreatedAt = table.Column<DateTime>(type: "TEXT", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_Households", x => x.Id);
                });
            migrationBuilder.CreateTable(
                name: "HouseholdMembers",
                columns: table => new
                {
                    HouseholdId = table.Column<Guid>(type: "TEXT", nullable: false),
                    UserId = table.Column<Guid>(type: "TEXT", nullable: false),
                    JoinedAt = table.Column<DateTime>(type: "TEXT", nullable: false),
                    Seq = table.Column<long>(type: "INTEGER", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_HouseholdMembers", x => new { x.HouseholdId, x.UserId });
                    table.ForeignKey(
                        name: "FK_HouseholdMembers_Households_HouseholdId",
                        column: x => x.HouseholdId,
                        principalTable: "Households",
                        principalColumn: "Id",
                        onDelete: ReferentialAction.Cascade);
                    table.ForeignKey(
                        name: "FK_HouseholdMembers_Users_UserId",
                        column: x => x.UserId,
                        principalTable: "Users",
                        principalColumn: "Id",
                        onDelete: ReferentialAction.Cascade);
                });
            migrationBuilder.CreateTable(
                name: "ShoppingLists",
                columns: table => new
                {
                    Id = table.Column<Guid>(type: "TEXT", nullable: false),
                    Name = table.Column<string>(type: "TEXT", nullable: false),
                    OwnerUserId = table.Column<Guid>(type: "TEXT", nullable: true),
                    HouseholdId = table.Column<Guid>(type: "TEXT", nullable: true),
                    UpdatedAt = table.Column<DateTime>(type: "TEXT", nullable: false),
                    IsDeleted = table.Column<bool>(type: "INTEGER", nullable: false),
                    Seq = table.Column<long>(type: "INTEGER", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_ShoppingLists", x => x.Id);
                    table.ForeignKey(
                        name: "FK_ShoppingLists_Households_HouseholdId",
                        column: x => x.HouseholdId,
                        principalTable: "Households",
                        principalColumn: "Id",
                        onDelete: ReferentialAction.Cascade);
                    table.ForeignKey(
                        name: "FK_ShoppingLists_Users_OwnerUserId",
                        column: x => x.OwnerUserId,
                        principalTable: "Users",
                        principalColumn: "Id",
                        onDelete: ReferentialAction.SetNull);
                });

            // Existing data, before the table rebuilds below enforce the new foreign keys: every user gets a
            // household and a shared list whose ids equal the user id, so the UserId columns (renamed to
            // HouseholdId / ListId further down) already point at them.
            migrationBuilder.Sql("""
                DELETE FROM PantryItems WHERE UserId NOT IN (SELECT Id FROM Users);
                DELETE FROM ShoppingListItems WHERE UserId NOT IN (SELECT Id FROM Users);
                INSERT INTO Households (Id, Name, CreatedAt) SELECT Id, Username, CreatedAt FROM Users;
                INSERT INTO HouseholdMembers (HouseholdId, UserId, JoinedAt, Seq) SELECT Id, Id, CreatedAt, 1 FROM Users;
                INSERT INTO ShoppingLists (Id, Name, OwnerUserId, HouseholdId, UpdatedAt, IsDeleted, Seq)
                    SELECT Id, 'Einkaufsliste', Id, Id, CreatedAt, 0, 1 FROM Users;
                """);


            migrationBuilder.DropIndex(
                name: "IX_Stores_Name",
                table: "Stores");

            migrationBuilder.DropColumn(
                name: "DeletedAt",
                table: "Stores");

            migrationBuilder.DropColumn(
                name: "UserId",
                table: "Stores");

            migrationBuilder.DropColumn(
                name: "DeletedAt",
                table: "StoreLocations");

            migrationBuilder.DropColumn(
                name: "UserId",
                table: "StoreLocations");

            migrationBuilder.DropColumn(
                name: "DeletedAt",
                table: "ShoppingListItems");

            migrationBuilder.DropColumn(
                name: "ExpiryDate",
                table: "ShoppingListItems");

            migrationBuilder.DropColumn(
                name: "IsGeneric",
                table: "ShoppingListItems");

            migrationBuilder.DropColumn(
                name: "DeletedAt",
                table: "PantryItems");

            migrationBuilder.DropColumn(
                name: "IsGeneric",
                table: "PantryItems");

            migrationBuilder.RenameColumn(
                name: "Version",
                table: "Stores",
                newName: "Seq");

            migrationBuilder.RenameColumn(
                name: "Version",
                table: "StoreLocations",
                newName: "Seq");

            migrationBuilder.RenameColumn(
                name: "Version",
                table: "ShoppingListItems",
                newName: "Seq");

            migrationBuilder.RenameColumn(
                name: "UserId",
                table: "ShoppingListItems",
                newName: "ListId");

            migrationBuilder.RenameIndex(
                name: "IX_ShoppingListItems_UserId",
                table: "ShoppingListItems",
                newName: "IX_ShoppingListItems_ListId");

            migrationBuilder.RenameColumn(
                name: "Version",
                table: "PantryItems",
                newName: "Seq");

            migrationBuilder.RenameColumn(
                name: "UserId",
                table: "PantryItems",
                newName: "HouseholdId");

            migrationBuilder.RenameIndex(
                name: "IX_PantryItems_UserId",
                table: "PantryItems",
                newName: "IX_PantryItems_HouseholdId");

            migrationBuilder.AddColumn<bool>(
                name: "IsAdmin",
                table: "Users",
                type: "INTEGER",
                nullable: false,
                defaultValue: false);

            migrationBuilder.CreateTable(
                name: "AppliedOps",
                columns: table => new
                {
                    OpId = table.Column<Guid>(type: "TEXT", nullable: false),
                    AppliedAt = table.Column<DateTime>(type: "TEXT", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_AppliedOps", x => x.OpId);
                });

            migrationBuilder.CreateTable(
                name: "CheckoffEvents",
                columns: table => new
                {
                    Id = table.Column<Guid>(type: "TEXT", nullable: false),
                    StoreLocationId = table.Column<Guid>(type: "TEXT", nullable: false),
                    ItemKey = table.Column<string>(type: "TEXT", nullable: false),
                    TripId = table.Column<Guid>(type: "TEXT", nullable: false),
                    Position = table.Column<int>(type: "INTEGER", nullable: false),
                    CreatedAt = table.Column<DateTime>(type: "TEXT", nullable: false),
                    Seq = table.Column<long>(type: "INTEGER", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_CheckoffEvents", x => x.Id);
                    table.ForeignKey(
                        name: "FK_CheckoffEvents_StoreLocations_StoreLocationId",
                        column: x => x.StoreLocationId,
                        principalTable: "StoreLocations",
                        principalColumn: "Id",
                        onDelete: ReferentialAction.Cascade);
                });


            migrationBuilder.CreateTable(
                name: "SyncState",
                columns: table => new
                {
                    Id = table.Column<int>(type: "INTEGER", nullable: false)
                        .Annotation("Sqlite:Autoincrement", true),
                    LastSeq = table.Column<long>(type: "INTEGER", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_SyncState", x => x.Id);
                });


            migrationBuilder.CreateTable(
                name: "Invites",
                columns: table => new
                {
                    Id = table.Column<Guid>(type: "TEXT", nullable: false),
                    CodeHash = table.Column<string>(type: "TEXT", nullable: false),
                    HouseholdId = table.Column<Guid>(type: "TEXT", nullable: false),
                    CreatedByUserId = table.Column<Guid>(type: "TEXT", nullable: false),
                    CreatedAt = table.Column<DateTime>(type: "TEXT", nullable: false),
                    ExpiresAt = table.Column<DateTime>(type: "TEXT", nullable: false),
                    UsedAt = table.Column<DateTime>(type: "TEXT", nullable: true),
                    UsedByUserId = table.Column<Guid>(type: "TEXT", nullable: true)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_Invites", x => x.Id);
                    table.ForeignKey(
                        name: "FK_Invites_Households_HouseholdId",
                        column: x => x.HouseholdId,
                        principalTable: "Households",
                        principalColumn: "Id",
                        onDelete: ReferentialAction.Cascade);
                });


            migrationBuilder.InsertData(
                table: "SyncState",
                columns: new[] { "Id", "LastSeq" },
                values: new object[] { 1, 0L });

            migrationBuilder.CreateIndex(
                name: "IX_Stores_Name",
                table: "Stores",
                column: "Name");

            migrationBuilder.CreateIndex(
                name: "IX_Stores_Seq",
                table: "Stores",
                column: "Seq");

            migrationBuilder.CreateIndex(
                name: "IX_StoreLocations_Seq",
                table: "StoreLocations",
                column: "Seq");

            migrationBuilder.CreateIndex(
                name: "IX_ShoppingListItems_Seq",
                table: "ShoppingListItems",
                column: "Seq");

            migrationBuilder.CreateIndex(
                name: "IX_PantryItems_Seq",
                table: "PantryItems",
                column: "Seq");

            migrationBuilder.CreateIndex(
                name: "IX_CheckoffEvents_Seq",
                table: "CheckoffEvents",
                column: "Seq");

            migrationBuilder.CreateIndex(
                name: "IX_CheckoffEvents_StoreLocationId",
                table: "CheckoffEvents",
                column: "StoreLocationId");

            migrationBuilder.CreateIndex(
                name: "IX_HouseholdMembers_UserId",
                table: "HouseholdMembers",
                column: "UserId");

            migrationBuilder.CreateIndex(
                name: "IX_Invites_CodeHash",
                table: "Invites",
                column: "CodeHash",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_Invites_HouseholdId",
                table: "Invites",
                column: "HouseholdId");

            migrationBuilder.CreateIndex(
                name: "IX_ShoppingLists_HouseholdId",
                table: "ShoppingLists",
                column: "HouseholdId");

            migrationBuilder.CreateIndex(
                name: "IX_ShoppingLists_OwnerUserId",
                table: "ShoppingLists",
                column: "OwnerUserId");

            migrationBuilder.CreateIndex(
                name: "IX_ShoppingLists_Seq",
                table: "ShoppingLists",
                column: "Seq");

            migrationBuilder.AddForeignKey(
                name: "FK_PantryItems_Households_HouseholdId",
                table: "PantryItems",
                column: "HouseholdId",
                principalTable: "Households",
                principalColumn: "Id",
                onDelete: ReferentialAction.Cascade);

            migrationBuilder.AddForeignKey(
                name: "FK_ShoppingListItems_ShoppingLists_ListId",
                table: "ShoppingListItems",
                column: "ListId",
                principalTable: "ShoppingLists",
                principalColumn: "Id",
                onDelete: ReferentialAction.Cascade);

        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropForeignKey(
                name: "FK_PantryItems_Households_HouseholdId",
                table: "PantryItems");

            migrationBuilder.DropForeignKey(
                name: "FK_ShoppingListItems_ShoppingLists_ListId",
                table: "ShoppingListItems");

            migrationBuilder.DropTable(
                name: "AppliedOps");

            migrationBuilder.DropTable(
                name: "CheckoffEvents");

            migrationBuilder.DropTable(
                name: "HouseholdMembers");

            migrationBuilder.DropTable(
                name: "Invites");

            migrationBuilder.DropTable(
                name: "ShoppingLists");

            migrationBuilder.DropTable(
                name: "SyncState");

            migrationBuilder.DropTable(
                name: "Households");

            migrationBuilder.DropIndex(
                name: "IX_Stores_Name",
                table: "Stores");

            migrationBuilder.DropIndex(
                name: "IX_Stores_Seq",
                table: "Stores");

            migrationBuilder.DropIndex(
                name: "IX_StoreLocations_Seq",
                table: "StoreLocations");

            migrationBuilder.DropIndex(
                name: "IX_ShoppingListItems_Seq",
                table: "ShoppingListItems");

            migrationBuilder.DropIndex(
                name: "IX_PantryItems_Seq",
                table: "PantryItems");

            migrationBuilder.DropColumn(
                name: "IsAdmin",
                table: "Users");

            migrationBuilder.RenameColumn(
                name: "Seq",
                table: "Stores",
                newName: "Version");

            migrationBuilder.RenameColumn(
                name: "Seq",
                table: "StoreLocations",
                newName: "Version");

            migrationBuilder.RenameColumn(
                name: "Seq",
                table: "ShoppingListItems",
                newName: "Version");

            migrationBuilder.RenameColumn(
                name: "ListId",
                table: "ShoppingListItems",
                newName: "UserId");

            migrationBuilder.RenameIndex(
                name: "IX_ShoppingListItems_ListId",
                table: "ShoppingListItems",
                newName: "IX_ShoppingListItems_UserId");

            migrationBuilder.RenameColumn(
                name: "Seq",
                table: "PantryItems",
                newName: "Version");

            migrationBuilder.RenameColumn(
                name: "HouseholdId",
                table: "PantryItems",
                newName: "UserId");

            migrationBuilder.RenameIndex(
                name: "IX_PantryItems_HouseholdId",
                table: "PantryItems",
                newName: "IX_PantryItems_UserId");

            migrationBuilder.AddColumn<DateTime>(
                name: "DeletedAt",
                table: "Stores",
                type: "TEXT",
                nullable: true);

            migrationBuilder.AddColumn<Guid>(
                name: "UserId",
                table: "Stores",
                type: "TEXT",
                nullable: false,
                defaultValue: new Guid("00000000-0000-0000-0000-000000000000"));

            migrationBuilder.AddColumn<DateTime>(
                name: "DeletedAt",
                table: "StoreLocations",
                type: "TEXT",
                nullable: true);

            migrationBuilder.AddColumn<Guid>(
                name: "UserId",
                table: "StoreLocations",
                type: "TEXT",
                nullable: false,
                defaultValue: new Guid("00000000-0000-0000-0000-000000000000"));

            migrationBuilder.AddColumn<DateTime>(
                name: "DeletedAt",
                table: "ShoppingListItems",
                type: "TEXT",
                nullable: true);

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

            migrationBuilder.AddColumn<DateTime>(
                name: "DeletedAt",
                table: "PantryItems",
                type: "TEXT",
                nullable: true);

            migrationBuilder.AddColumn<bool>(
                name: "IsGeneric",
                table: "PantryItems",
                type: "INTEGER",
                nullable: false,
                defaultValue: false);

            migrationBuilder.CreateIndex(
                name: "IX_Stores_Name",
                table: "Stores",
                column: "Name",
                unique: true);
        }
    }
}
