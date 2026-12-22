using Microsoft.EntityFrameworkCore;
using WhatsThere.Api.Data;
using WhatsThere.Api.Models;

namespace WhatsThere.Api.Services.Products;

public sealed class CachedProductLookupStrategy(AppDbContext db) : IProductLookupStrategy
{
    public Task<Product?> FindAsync(string barcode, CancellationToken cancellationToken) =>
        // Rows cached before product details existed fall through to Open Food Facts once.
        db.Products.AsNoTracking()
            .FirstOrDefaultAsync(product => product.Barcode == barcode && product.DetailsFetchedAt != null, cancellationToken);
}
