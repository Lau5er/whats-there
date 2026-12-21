using Microsoft.EntityFrameworkCore;
using WhatsThere.Api.Data;
using WhatsThere.Api.Models;

namespace WhatsThere.Api.Services.Products;

public sealed class CachedProductLookupStrategy(AppDbContext db) : IProductLookupStrategy
{
    public Task<Product?> FindAsync(string barcode, CancellationToken cancellationToken) =>
        db.Products.AsNoTracking()
            .FirstOrDefaultAsync(product => product.Barcode == barcode, cancellationToken);
}
