using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace WhatsThere.Api.Migrations
{
    /// <inheritdoc />
    public partial class MoveDataToHouseholds : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            // Oldest user becomes admin; the cursor starts above every existing row (Seq = old Version >= 1).
            migrationBuilder.Sql("""
                UPDATE Users SET IsAdmin = 1 WHERE Id = (SELECT Id FROM Users ORDER BY CreatedAt LIMIT 1);
                UPDATE SyncState SET LastSeq = (SELECT MAX(s) FROM (
                    SELECT 1 AS s UNION ALL SELECT MAX(Seq) FROM Stores UNION ALL SELECT MAX(Seq) FROM StoreLocations
                    UNION ALL SELECT MAX(Seq) FROM ShoppingListItems UNION ALL SELECT MAX(Seq) FROM PantryItems)) WHERE Id = 1;
                UPDATE Stores SET Seq = 1 WHERE Seq < 1;
                UPDATE StoreLocations SET Seq = 1 WHERE Seq < 1;
                UPDATE ShoppingListItems SET Seq = 1 WHERE Seq < 1;
                UPDATE PantryItems SET Seq = 1 WHERE Seq < 1;
                """);


        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {

        }
    }
}
