using Microsoft.EntityFrameworkCore.Infrastructure;
using Microsoft.EntityFrameworkCore.Migrations;
using WhatsThere.Api.Data;

#nullable disable

namespace WhatsThere.Api.Migrations;

[DbContext(typeof(AppDbContext))]
[Migration("20261030170000_AddPantryItemImageUrl")]
public partial class AddPantryItemImageUrl : Migration
{
    protected override void Up(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.AddColumn<string>(
            name: "ImageUrl",
            table: "PantryItems",
            type: "TEXT",
            nullable: true);
    }

    protected override void Down(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.DropColumn(
            name: "ImageUrl",
            table: "PantryItems");
    }
}
