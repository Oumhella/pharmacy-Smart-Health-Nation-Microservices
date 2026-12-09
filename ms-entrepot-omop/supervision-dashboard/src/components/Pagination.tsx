interface PaginationProps {
  totalItems: number;
  pageSize: number;
  currentPage: number;
  onPageChange: (page: number) => void;
  ariaLabel?: string;
}

export function paginer<T>(items: T[], currentPage: number, pageSize: number): T[] {
  const totalPages = Math.max(1, Math.ceil(items.length / pageSize));
  const safePage = Math.min(Math.max(1, currentPage), totalPages);
  const start = (safePage - 1) * pageSize;
  return items.slice(start, start + pageSize);
}

export function Pagination({
  totalItems,
  pageSize,
  currentPage,
  onPageChange,
  ariaLabel = "Pagination du tableau",
}: PaginationProps) {
  const totalPages = Math.max(1, Math.ceil(totalItems / pageSize));
  if (totalItems <= pageSize) {
    return null;
  }

  const safePage = Math.min(Math.max(1, currentPage), totalPages);
  const debut = (safePage - 1) * pageSize + 1;
  const fin = Math.min(safePage * pageSize, totalItems);

  return (
    <nav className="pagination-bar" aria-label={ariaLabel}>
      <span className="pagination-info">
        {debut}–{fin} sur {totalItems}
      </span>
      <div className="pagination-controls">
        <button
          type="button"
          className="btn btn-secondary btn-sm"
          disabled={safePage <= 1}
          onClick={(e) => {
            e.stopPropagation();
            onPageChange(safePage - 1);
          }}
        >
          Précédent
        </button>
        <span className="pagination-page">
          Page {safePage} / {totalPages}
        </span>
        <button
          type="button"
          className="btn btn-secondary btn-sm"
          disabled={safePage >= totalPages}
          onClick={(e) => {
            e.stopPropagation();
            onPageChange(safePage + 1);
          }}
        >
          Suivant
        </button>
      </div>
    </nav>
  );
}
