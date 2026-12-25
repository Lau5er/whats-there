using System;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace WhatsThere.Api.Migrations
{
    /// <inheritdoc />
    public partial class SignedOutEverywhere : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.AddColumn<DateTime>(
                name: "SignedOutEverywhereAt",
                table: "Users",
                type: "TEXT",
                nullable: true);
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropColumn(
                name: "SignedOutEverywhereAt",
                table: "Users");
        }
    }
}
