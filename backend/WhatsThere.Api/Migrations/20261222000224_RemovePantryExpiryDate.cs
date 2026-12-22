using System;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace WhatsThere.Api.Migrations
{
    /// <inheritdoc />
    public partial class RemovePantryExpiryDate : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropColumn(
                name: "ExpiryDate",
                table: "PantryItems");
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.AddColumn<DateTime>(
                name: "ExpiryDate",
                table: "PantryItems",
                type: "TEXT",
                nullable: true);
        }
    }
}
