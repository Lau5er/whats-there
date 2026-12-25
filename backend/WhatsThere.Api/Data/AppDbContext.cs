using Microsoft.EntityFrameworkCore;
using WhatsThere.Api.Models;

namespace WhatsThere.Api.Data;

public class AppDbContext(DbContextOptions<AppDbContext> options) : DbContext(options)
{
    public DbSet<User> Users => Set<User>();
    public DbSet<RefreshToken> RefreshTokens => Set<RefreshToken>();
    public DbSet<Household> Households => Set<Household>();
    public DbSet<HouseholdMember> HouseholdMembers => Set<HouseholdMember>();
    public DbSet<Invite> Invites => Set<Invite>();
    public DbSet<Product> Products => Set<Product>();
    public DbSet<PantryItem> PantryItems => Set<PantryItem>();
    public DbSet<ShoppingList> ShoppingLists => Set<ShoppingList>();
    public DbSet<ShoppingListItem> ShoppingListItems => Set<ShoppingListItem>();
    public DbSet<Store> Stores => Set<Store>();
    public DbSet<StoreLocation> StoreLocations => Set<StoreLocation>();
    public DbSet<CheckoffEvent> CheckoffEvents => Set<CheckoffEvent>();
    public DbSet<AppliedOp> AppliedOps => Set<AppliedOp>();
    public DbSet<HistoryEvent> HistoryEvents => Set<HistoryEvent>();
    public DbSet<SyncState> SyncState => Set<SyncState>();
    public DbSet<FailedLogin> FailedLogins => Set<FailedLogin>();
    public DbSet<KnownDevice> KnownDevices => Set<KnownDevice>();
    public DbSet<ItemPhoto> ItemPhotos => Set<ItemPhoto>();

    protected override void OnModelCreating(ModelBuilder modelBuilder)
    {
        modelBuilder.Entity<KnownDevice>().HasIndex(d => new { d.UserId, d.KeyHash }).IsUnique();
        modelBuilder.Entity<ItemPhoto>().HasIndex(p => p.HouseholdId);
        modelBuilder.Entity<User>(entity =>
        {
            // "Anna" and "anna" are the same login: comparisons and the unique index ignore case
            // (SQLite NOCASE folds A-Z only), while the name keeps the spelling it was created with.
            entity.Property(u => u.Username).UseCollation("NOCASE");
            entity.HasIndex(u => u.Username).IsUnique();
            entity.HasMany(u => u.RefreshTokens)
                .WithOne(r => r.User)
                .HasForeignKey(r => r.UserId)
                .OnDelete(DeleteBehavior.Cascade);
        });

        modelBuilder.Entity<RefreshToken>(entity =>
            entity.HasIndex(r => r.TokenHash).IsUnique());

        modelBuilder.Entity<FailedLogin>(entity =>
        {
            entity.Property(f => f.Username).HasMaxLength(100);
            entity.HasIndex(f => new { f.Username, f.At });
            entity.HasIndex(f => f.At);
        });

        modelBuilder.Entity<HouseholdMember>(entity =>
        {
            entity.HasKey(m => new { m.HouseholdId, m.UserId });
            entity.HasOne(m => m.Household).WithMany(h => h.Members)
                .HasForeignKey(m => m.HouseholdId).OnDelete(DeleteBehavior.Cascade);
            entity.HasOne(m => m.User).WithMany(u => u.Memberships)
                .HasForeignKey(m => m.UserId).OnDelete(DeleteBehavior.Cascade);
        });

        modelBuilder.Entity<Invite>(entity =>
        {
            entity.HasIndex(i => i.CodeHash).IsUnique();
            entity.HasOne<Household>().WithMany()
                .HasForeignKey(i => i.HouseholdId).OnDelete(DeleteBehavior.Cascade);
        });

        modelBuilder.Entity<Product>(entity =>
            entity.HasKey(p => p.Barcode));

        modelBuilder.Entity<Store>(entity =>
        {
            // Not unique: two offline devices may both create "Lidl"; the app can merge them later.
            entity.HasIndex(s => s.Name);
            entity.HasIndex(s => s.Seq);
            entity.HasMany(s => s.Locations)
                .WithOne()
                .HasForeignKey(l => l.StoreId)
                .OnDelete(DeleteBehavior.Cascade);
        });

        modelBuilder.Entity<StoreLocation>(entity =>
        {
            entity.HasIndex(l => l.StoreId);
            entity.HasIndex(l => l.Seq);
        });

        modelBuilder.Entity<ShoppingList>(entity =>
        {
            entity.HasOne<User>().WithMany()
                .HasForeignKey(l => l.OwnerUserId).OnDelete(DeleteBehavior.SetNull);
            entity.HasOne<Household>().WithMany()
                .HasForeignKey(l => l.HouseholdId).OnDelete(DeleteBehavior.Cascade);
            entity.HasIndex(l => l.Seq);
        });

        modelBuilder.Entity<ShoppingListItem>(entity =>
        {
            entity.HasOne<ShoppingList>().WithMany()
                .HasForeignKey(i => i.ListId).OnDelete(DeleteBehavior.Cascade);
            entity.HasOne(i => i.Store).WithMany()
                .HasForeignKey(i => i.StoreId).OnDelete(DeleteBehavior.SetNull);
            entity.HasIndex(i => i.ListId);
            entity.HasIndex(i => i.Seq);
        });

        modelBuilder.Entity<PantryItem>(entity =>
        {
            entity.HasOne<Household>().WithMany()
                .HasForeignKey(p => p.HouseholdId).OnDelete(DeleteBehavior.Cascade);
            entity.HasOne(p => p.Store).WithMany()
                .HasForeignKey(p => p.StoreId).OnDelete(DeleteBehavior.SetNull);
            entity.HasIndex(p => p.HouseholdId);
            entity.HasIndex(p => p.Seq);
        });

        modelBuilder.Entity<CheckoffEvent>(entity =>
        {
            entity.HasOne<StoreLocation>().WithMany()
                .HasForeignKey(e => e.StoreLocationId).OnDelete(DeleteBehavior.Cascade);
            entity.HasIndex(e => e.Seq);
        });

        modelBuilder.Entity<AppliedOp>(entity => entity.HasKey(o => o.OpId));
        modelBuilder.Entity<HistoryEvent>(entity =>
        {
            entity.HasIndex(e => e.At);
            entity.HasIndex(e => e.ItemId);
        });

        modelBuilder.Entity<SyncState>(entity =>
            entity.HasData(new SyncState { Id = 1, LastSeq = 0 }));
    }
}
