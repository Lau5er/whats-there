using Microsoft.EntityFrameworkCore;
using WhatsThere.Api.Data;
using WhatsThere.Api.Models;

namespace WhatsThere.Api.Services.Products;

public sealed class CachedProductLookupStrategy(AppDbContext db) : IProductLookupStrategy
{
    // Products change now and then (recipes, Nutri-Score updates, community fixes): refresh after a month.
    public static readonly TimeSpan MaxAge = TimeSpan.FromDays(30);

    public static bool IsFresh(Product product) => product.DetailsFetchedAt > DateTime.UtcNow - MaxAge;

    public async Task<Product?> FindAsync(string barcode, CancellationToken cancellationToken)
    {
        // Older rows, and rows from before product details existed, fall through to Open Food Facts.
        var product = await db.Products.AsNoTracking().FirstOrDefaultAsync(p => p.Barcode == barcode, cancellationToken);
        return product is not null && IsFresh(product) ? product : null;
    }
}
