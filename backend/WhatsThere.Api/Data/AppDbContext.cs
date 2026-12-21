using Microsoft.EntityFrameworkCore;
using WhatsThere.Api.Models;

namespace WhatsThere.Api.Data;

public class AppDbContext(DbContextOptions<AppDbContext> options) : DbContext(options)
{
    public DbSet<User> Users => Set<User>();
    public DbSet<RefreshToken> RefreshTokens => Set<RefreshToken>();
    public DbSet<Product> Products => Set<Product>();
    public DbSet<PantryItem> PantryItems => Set<PantryItem>();
    public DbSet<ShoppingListItem> ShoppingListItems => Set<ShoppingListItem>();
    public DbSet<Store> Stores => Set<Store>();
    // JETZT DABEI:
    public DbSet<StoreLocation> StoreLocations => Set<StoreLocation>();

    protected override void OnModelCreating(ModelBuilder modelBuilder)
    {
        modelBuilder.Entity<User>(entity =>
        {
            entity.HasIndex(u => u.Username).IsUnique();
            entity.HasMany(u => u.RefreshTokens)
                .WithOne(r => r.User)
                .HasForeignKey(r => r.UserId)
                .OnDelete(DeleteBehavior.Cascade);
        });

        modelBuilder.Entity<RefreshToken>(entity =>
            entity.HasIndex(r => r.TokenHash).IsUnique());

        modelBuilder.Entity<Product>(entity =>
            entity.HasKey(p => p.Barcode));

        modelBuilder.Entity<Store>(entity =>
        {
            entity.HasKey(s => s.Id);
            // Ladenname ist instanzweit eindeutig (kein doppelter "Lidl"):
            entity.HasIndex(s => s.Name).IsUnique();

            // Wird eine Kette gelöscht, werden ihre Filialen mitgelöscht:
            entity.HasMany(s => s.Locations)
                .WithOne()
                .HasForeignKey(l => l.StoreId)
                .OnDelete(DeleteBehavior.Cascade);
        });

        modelBuilder.Entity<StoreLocation>(entity =>
        {
            entity.HasKey(l => l.Id);
            entity.HasIndex(l => l.StoreId);
        });

        modelBuilder.Entity<ShoppingListItem>(entity =>
        {
            entity.HasOne(s => s.Store)
                .WithMany()
                .HasForeignKey(s => s.StoreId)
                .OnDelete(DeleteBehavior.SetNull);
            entity.HasIndex(s => s.StoreId);
            entity.HasIndex(s => s.UserId);
        });

        modelBuilder.Entity<PantryItem>(entity =>
        {
            entity.HasOne(p => p.Store)
                .WithMany()
                .HasForeignKey(p => p.StoreId)
                .OnDelete(DeleteBehavior.SetNull);
            entity.HasIndex(p => p.StoreId);
            entity.HasIndex(p => p.UserId);
        });
    }
}