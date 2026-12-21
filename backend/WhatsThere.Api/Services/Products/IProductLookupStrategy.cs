using WhatsThere.Api.Models;

namespace WhatsThere.Api.Services.Products;

public interface IProductLookupStrategy
{
    Task<Product?> FindAsync(string barcode, CancellationToken cancellationToken);
}
